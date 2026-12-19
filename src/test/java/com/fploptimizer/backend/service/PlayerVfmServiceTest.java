package com.fploptimizer.backend.service;

import com.fploptimizer.backend.dto.advisor.VfmPlayerAggregate;
import com.fploptimizer.backend.dto.advisor.VfmPlayerDto;
import com.fploptimizer.backend.entity.Position;
import com.fploptimizer.backend.repository.PlayerGameweekLogRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test suite verifying query delegation, limit clamping, and DGW aggregation mapping in PlayerVfmService.
 */
@ExtendWith(MockitoExtension.class)
class PlayerVfmServiceTest {

    @Mock
    private PlayerGameweekLogRepository playerGameweekLogRepository;

    @InjectMocks
    private PlayerVfmService playerVfmService;

    @Test
    @DisplayName("Should delegate filtering and bounded Pageable to repository and compute VFM scores")
    void shouldDelegateToRepositoryAndMapVfmScores() {
        List<VfmPlayerAggregate> aggregates = List.of(
                new VfmPlayerAggregate(101, 1, "Top DEF", "TEST", Position.DEF, 5.0, 6.0, 82.0, "a", ""),
                new VfmPlayerAggregate(102, 2, "Good MID", "TEST", Position.MID, 6.0, 6.6, 80.0, "a", ""),
                new VfmPlayerAggregate(103, 3, "Premium FWD", "TEST", Position.FWD, 15.0, 7.5, 82.0, "a", "")
        );

        when(playerGameweekLogRepository.findTopVfmPlayers(
                eq(7), anyString(), isNull(), isNull(), eq(60.0), any(Pageable.class)))
                .thenReturn(aggregates);

        List<VfmPlayerDto> result = playerVfmService.getTopVfmPlayers(7, null, null, 60.0, 10);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(playerGameweekLogRepository).findTopVfmPlayers(
                eq(7), eq("2026-2027"), isNull(), isNull(), eq(60.0), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue()).isEqualTo(PageRequest.of(0, 10));

        assertThat(result).hasSize(3);
        assertThat(result.get(0).webName()).isEqualTo("Top DEF");
        assertThat(result.get(0).vfmScore()).isEqualTo(1.2);
        assertThat(result.get(1).webName()).isEqualTo("Good MID");
        assertThat(result.get(1).vfmScore()).isEqualTo(1.1);
        assertThat(result.get(2).webName()).isEqualTo("Premium FWD");
        assertThat(result.get(2).vfmScore()).isEqualTo(0.5);
    }

    @Test
    @DisplayName("Should pass position and maxPrice filters and clamp limit into [1, 100]")
    void shouldPassFiltersAndClampLimit() {
        VfmPlayerAggregate midAgg = new VfmPlayerAggregate(
                102, 2, "Good MID", "TEST", Position.MID, 6.0, 6.6, 80.0, "a", "");
        when(playerGameweekLogRepository.findTopVfmPlayers(
                eq(7), anyString(), eq(Position.MID), eq(7.0), eq(60.0), any(Pageable.class)))
                .thenReturn(List.of(midAgg));

        List<VfmPlayerDto> result = playerVfmService.getTopVfmPlayers(7, Position.MID, 7.0, 60.0, 250);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(playerGameweekLogRepository).findTopVfmPlayers(
                eq(7), eq("2026-2027"), eq(Position.MID), eq(7.0), eq(60.0), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue()).isEqualTo(PageRequest.of(0, 100));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).webName()).isEqualTo("Good MID");
        assertThat(result.get(0).position()).isEqualTo(Position.MID);
        assertThat(result.get(0).currentPrice()).isLessThanOrEqualTo(7.0);
    }

    @Test
    @DisplayName("Should map aggregated Double Gameweek player into a single VfmPlayerDto with combined xP and minutes")
    void shouldMapAggregatedDgwPlayer() {
        VfmPlayerAggregate dgwAgg = new VfmPlayerAggregate(
                201, 20, "DGW Star", "DGW", Position.MID, 5.0, 10.5, 155.0, "a", "");
        when(playerGameweekLogRepository.findTopVfmPlayers(
                eq(25), anyString(), isNull(), isNull(), eq(60.0), any(Pageable.class)))
                .thenReturn(List.of(dgwAgg));

        List<VfmPlayerDto> result = playerVfmService.getTopVfmPlayers(25, null, null, 60.0, 5);

        assertThat(result).hasSize(1);
        VfmPlayerDto dto = result.get(0);
        assertThat(dto.webName()).isEqualTo("DGW Star");
        assertThat(dto.projectedXp()).isEqualTo(10.5);
        assertThat(dto.projectedMinutes()).isEqualTo(155.0);
        assertThat(dto.vfmScore()).isEqualTo(2.1);
    }
}
