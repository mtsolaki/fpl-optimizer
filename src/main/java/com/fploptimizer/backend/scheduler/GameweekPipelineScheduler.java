package com.fploptimizer.backend.scheduler;

import com.fploptimizer.backend.service.sync.FplDataSyncService;
import com.fploptimizer.backend.service.GameweekReconciliationService;
import com.fploptimizer.backend.service.projection.GameweekProjectionBatchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Orchestrator responsible for the automated lifecycle execution of the FPL data pipeline.
 *
 * <p>Coordinates recurring scheduled cron tasks and startup event listeners to guarantee that
 * data synchronization, match outcome settlements, and mathematical projections remain up to date.
 * The pipeline executes sequentially across three critical stages:
 * <ol>
 *   <li><b>Metadata Ingestion:</b> Pulls the latest static metadata and fixture statuses via {@link FplDataSyncService}.</li>
 *   <li><b>Historical Reconciliation:</b> Resolves and settles realized outcomes for finalized gameweeks via {@link GameweekReconciliationService}.</li>
 *   <li><b>Batch Projections:</b> Executes backfilling for missing completed gameweeks and generates forward-looking multi-gameweek projections via {@link GameweekProjectionBatchService}.</li>
 * </ol>
 * </p>
 *
 * @author Maria Tsolaki
 * @version 1.0
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "fpl.pipeline", name = "enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class GameweekPipelineScheduler {

    private final FplDataSyncService fplDataSyncService;
    private final GameweekReconciliationService reconciliationService;
    private final GameweekProjectionBatchService projectionBatchService;

    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${fpl.current-season:2026-2027}")
    private String currentSeason = "2026-2027";

    @Value("${fpl.pipeline.projection-horizon:5}")
    private int projectionHorizon = 5;

    /**
     * Application lifecycle hook executed asynchronously after the Spring application context initializes.
     *
     * <p>Ensures immediate cold-start synchronization without blocking application startup.</p>
     *
     * @see ApplicationReadyEvent
     */
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void executeOnStartup() {
        log.info("Application initialized. Running initial pipeline synchronization asynchronously...");
        executePipeline();
    }

    /**
     * Recurring cron job driven by {@code fpl.pipeline.cron} (defaults to the top of every hour).
     *
     * <p>Maintains near real-time synchronization with official FPL price changes, injury reports,
     * fixture status updates, and completed match results.</p>
     */
    @Scheduled(cron = "${fpl.pipeline.cron:0 0 * * * *}")
    public void executeScheduledPipeline() {
        log.info("Starting scheduled pipeline execution...");
        executePipeline();
    }

    /**
     * Orchestrates the linear, multiphase execution of the data pipeline.
     *
     * <p>Guarded by an {@link AtomicBoolean} to prevent overlapping executions and wrapped in an
     * isolated exception-handling boundary so failures never wedge future runs.</p>
     */
    void executePipeline() {
        if (!running.compareAndSet(false, true)) {
            log.warn("Pipeline execution is already in progress. Skipping overlapping run.");
            return;
        }

        try {
            // Step 1: Update static metadata (injuries, price changes, fixture scores, gameweek status)
            log.info("Pipeline Step 1: Synchronizing FPL static data and fixtures...");
            fplDataSyncService.fetchStaticData();

            // Step 2: Reconcile outcomes for any finished gameweeks lacking settled data
            log.info("Pipeline Step 2: Reconciling gameweek outcomes...");
            reconciliationService.reconcileMissingGameweekOutcomes(currentSeason);

            // Step 3: Projection Pipeline Trigger
            log.info("Pipeline Step 3: Triggering model projections...");

            // 3a. Historical backfill (runs ONLY for completed GWs missing projections)
            projectionBatchService.runProjectionsForCompletedGameweeks();

            // 3b. Forward-looking multi-gameweek projections (configured horizon)
            projectionBatchService.runProjectionsForUpcomingGameweeks(projectionHorizon);

            log.info("Pipeline executed successfully.");
        } catch (Exception e) {
            log.error("Pipeline execution failed: {}", e.getMessage(), e);
        } finally {
            running.set(false);
        }
    }
}