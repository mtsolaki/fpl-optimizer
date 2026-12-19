package com.fploptimizer.backend.scheduler;

import com.fploptimizer.backend.service.GameweekReconciliationService;
import com.fploptimizer.backend.service.projection.GameweekProjectionBatchService;
import com.fploptimizer.backend.service.sync.FplDataSyncService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GameweekPipelineSchedulerTest {

    @Mock
    private FplDataSyncService fplDataSyncService;

    @Mock
    private GameweekReconciliationService reconciliationService;

    @Mock
    private GameweekProjectionBatchService projectionBatchService;

    @InjectMocks
    private GameweekPipelineScheduler scheduler;

    @Test
    @DisplayName("Should skip overlapping execution while a pipeline run is already active")
    void shouldSkipOverlappingRun() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        doAnswer(invocation -> {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return null;
        }).when(fplDataSyncService).fetchStaticData();

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> firstRun = executor.submit(scheduler::executeScheduledPipeline);
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

            // Second concurrent invocation should skip immediately
            scheduler.executeScheduledPipeline();

            release.countDown();
            firstRun.get(5, TimeUnit.SECONDS);
        }

        // First run executed once; overlapping run was skipped
        verify(fplDataSyncService, times(1)).fetchStaticData();
        verify(projectionBatchService, times(1)).runProjectionsForUpcomingGameweeks(5);

        // After first run completes, a subsequent run should execute
        scheduler.executeScheduledPipeline();
        verify(fplDataSyncService, times(2)).fetchStaticData();
    }

    @Test
    @DisplayName("Should reset running guard in finally block after exception so next run executes")
    void shouldResetGuardAfterException() {
        doThrow(new RuntimeException("API down"))
                .doNothing()
                .when(fplDataSyncService).fetchStaticData();

        scheduler.executePipeline();
        scheduler.executePipeline();

        verify(fplDataSyncService, times(2)).fetchStaticData();
        verify(projectionBatchService, times(1)).runProjectionsForUpcomingGameweeks(5);
    }
}
