package com.fploptimizer.backend.service.sync;

import com.fploptimizer.backend.client.FplApiClient;
import com.fploptimizer.backend.dto.live.LiveElementDto;
import com.fploptimizer.backend.dto.live.LiveExplainDto;
import com.fploptimizer.backend.dto.live.LiveGameweekResponseDto;
import com.fploptimizer.backend.dto.live.LiveStatsDto;
import com.fploptimizer.backend.entity.Fixture;
import com.fploptimizer.backend.entity.Gameweek;
import com.fploptimizer.backend.entity.Player;
import com.fploptimizer.backend.entity.PlayerGameweekLog;
import com.fploptimizer.backend.entity.Team;
import com.fploptimizer.backend.entity.player.PlayerGameweekProjection;
import com.fploptimizer.backend.repository.FixtureRepository;
import com.fploptimizer.backend.repository.GameweekRepository;
import com.fploptimizer.backend.repository.PlayerGameweekLogRepository;
import com.fploptimizer.backend.repository.PlayerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LiveGameweekSyncServiceTest {

    @Mock
    private FplApiClient fplApiClient;

    @Mock
    private PlayerGameweekLogRepository logRepository;

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private FixtureRepository fixtureRepository;

    @Mock
    private GameweekRepository gameweekRepository;

    @InjectMocks
    private LiveGameweekSyncService syncService;

    @Test
    @DisplayName("Should fail fast without calling FPL API when Gameweek is missing")
    void shouldFailFastWhenGameweekIsMissing() {
        when(gameweekRepository.findById(99)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> syncService.syncEntireGameweek(99, "2026-2027"))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("99");

        verifyNoInteractions(fplApiClient);
    }

    @Test
    @DisplayName("Should persist per-fixture outcomes and prediction deltas for DGW players")
    @SuppressWarnings("unchecked")
    void shouldPersistPerFixtureOutcomesInDoubleGameweek() {
        int gwId = 25;
        String season = "2026-2027";
        Gameweek gw = new Gameweek();
        gw.setId(gwId);

        Player player = new Player();
        player.setId(10);
        player.setCode(1001);

        PlayerGameweekLog log1 = buildLog(player, gw, 101, 5.0);
        PlayerGameweekLog log2 = buildLog(player, gw, 102, 4.0);

        LiveStatsDto combinedStats = new LiveStatsDto();
        combinedStats.setStarts(2);
        combinedStats.setMinutes(150);
        combinedStats.setBps(50);
        combinedStats.setExpectedGoals("1.50");
        combinedStats.setExpectedAssists("0.50");
        combinedStats.setExpectedGoalsConceded("1.00");
        combinedStats.setTotalPoints(14);

        LiveExplainDto explain1 = new LiveExplainDto();
        explain1.setFixtureId(101);
        explain1.setStats(List.of(
                new LiveExplainDto.ExplainStatDto("minutes", 2, 90),
                new LiveExplainDto.ExplainStatDto("goals_scored", 5, 1),
                new LiveExplainDto.ExplainStatDto("bonus", 3, 3)
        )); // total = 10 pts, delta = 10 - 5.0 = +5.0

        LiveExplainDto explain2 = new LiveExplainDto();
        explain2.setFixtureId(102);
        explain2.setStats(List.of(
                new LiveExplainDto.ExplainStatDto("minutes", 2, 60),
                new LiveExplainDto.ExplainStatDto("assists", 3, 1),
                new LiveExplainDto.ExplainStatDto("yellow_cards", -1, 1)
        )); // total = 4 pts, delta = 4 - 4.0 = 0.0

        LiveElementDto element = new LiveElementDto();
        element.setId(10);
        element.setStats(combinedStats);
        element.setExplain(List.of(explain1, explain2));

        LiveGameweekResponseDto response = new LiveGameweekResponseDto();
        response.setElements(List.of(element));

        when(gameweekRepository.findById(gwId)).thenReturn(Optional.of(gw));
        when(fplApiClient.getLiveGameweekData(gwId)).thenReturn(response);
        when(playerRepository.findAll()).thenReturn(List.of(player));
        when(fixtureRepository.findByGameweek(gwId)).thenReturn(List.of(log1.getFixture(), log2.getFixture()));
        when(logRepository.findAllByGameweekIdAndSeason(gwId, season)).thenReturn(List.of(log1, log2));

        syncService.syncEntireGameweek(gwId, season);

        verify(logRepository, never()).findByFplPlayerIdAndFixtureIdAndSeason(anyInt(), anyInt(), anyString());
        verify(playerRepository, never()).findByFplId(anyInt());
        verify(fixtureRepository, never()).findById(anyInt());

        ArgumentCaptor<List<PlayerGameweekLog>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(logRepository).saveAll(savedCaptor.capture());

        List<PlayerGameweekLog> saved = savedCaptor.getValue();
        assertThat(saved).hasSize(2);

        // Fixture 101: 90/150 = 0.6 share
        assertThat(log1.getOutcome().getWasStarter()).isTrue();
        assertThat(log1.getOutcome().getActualMinutes()).isEqualTo(90);
        assertThat(log1.getOutcome().getActualGoals()).isEqualTo(1);
        assertThat(log1.getOutcome().getActualBonus()).isEqualTo(3);
        assertThat(log1.getOutcome().getActualTotalPoints()).isEqualTo(10);
        assertThat(log1.getOutcome().getActualBps()).isEqualTo(30);
        assertThat(log1.getOutcome().getActualXg()).isCloseTo(0.90, within(0.001));
        assertThat(log1.getOutcome().getPredictionDelta()).isCloseTo(5.0, within(0.001));

        // Fixture 102: 60/150 = 0.4 share
        assertThat(log2.getOutcome().getWasStarter()).isTrue();
        assertThat(log2.getOutcome().getActualMinutes()).isEqualTo(60);
        assertThat(log2.getOutcome().getActualAssists()).isEqualTo(1);
        assertThat(log2.getOutcome().getActualYellowCards()).isEqualTo(1);
        assertThat(log2.getOutcome().getActualTotalPoints()).isEqualTo(4);
        assertThat(log2.getOutcome().getActualBps()).isEqualTo(20);
        assertThat(log2.getOutcome().getActualXg()).isCloseTo(0.60, within(0.001));
        assertThat(log2.getOutcome().getPredictionDelta()).isCloseTo(0.0, within(0.001));
    }

    @Test
    @DisplayName("Should mark SGW player with starts >= 1 as starter and map full stats")
    void shouldMapSingleGameweekOutcomeWithStartsGreaterOrEqualOne() {
        int gwId = 26;
        String season = "2026-2027";
        Gameweek gw = new Gameweek();
        gw.setId(gwId);

        Player player = new Player();
        player.setId(11);
        player.setCode(1002);

        PlayerGameweekLog log = buildLog(player, gw, 201, 4.5);

        LiveStatsDto stats = new LiveStatsDto();
        stats.setStarts(1);
        stats.setMinutes(90);
        stats.setTotalPoints(7);
        stats.setExpectedGoals("0.45");
        stats.setExpectedAssists("0.15");
        stats.setExpectedGoalsConceded("0.80");

        LiveExplainDto explain = new LiveExplainDto();
        explain.setFixtureId(201);

        LiveElementDto element = new LiveElementDto();
        element.setId(11);
        element.setStats(stats);
        element.setExplain(List.of(explain));

        LiveGameweekResponseDto response = new LiveGameweekResponseDto();
        response.setElements(List.of(element));

        when(gameweekRepository.findById(gwId)).thenReturn(Optional.of(gw));
        when(fplApiClient.getLiveGameweekData(gwId)).thenReturn(response);
        when(playerRepository.findAll()).thenReturn(List.of(player));
        when(fixtureRepository.findByGameweek(gwId)).thenReturn(List.of(log.getFixture()));
        when(logRepository.findAllByGameweekIdAndSeason(gwId, season)).thenReturn(List.of(log));

        syncService.syncEntireGameweek(gwId, season);

        assertThat(log.getOutcome().getWasStarter()).isTrue();
        assertThat(log.getOutcome().getActualMinutes()).isEqualTo(90);
        assertThat(log.getOutcome().getActualTotalPoints()).isEqualTo(7);
        assertThat(log.getOutcome().getPredictionDelta()).isCloseTo(2.5, within(0.001));
    }

    @Test
    @DisplayName("Should create backfill log from pre-loaded maps without per-row lookups")
    @SuppressWarnings("unchecked")
    void shouldCreateBackfillLogFromPreloadedMaps() {
        int gwId = 27;
        String season = "2026-2027";
        Gameweek gw = new Gameweek();
        gw.setId(gwId);

        Team home = new Team();
        home.setId(1);
        Team away = new Team();
        away.setId(2);

        Player player = new Player();
        player.setId(12);
        player.setCode(1003);
        player.setTeam(home);
        player.setStatus("a");

        Fixture fixture = new Fixture();
        fixture.setId(301);
        fixture.setHomeTeam(home);
        fixture.setAwayTeam(away);
        fixture.setHomeTeamDifficulty(2);
        fixture.setAwayTeamDifficulty(4);

        LiveStatsDto stats = new LiveStatsDto();
        stats.setStarts(1);
        stats.setMinutes(90);
        stats.setTotalPoints(6);

        LiveExplainDto explain = new LiveExplainDto();
        explain.setFixtureId(301);

        LiveElementDto element = new LiveElementDto();
        element.setId(12);
        element.setStats(stats);
        element.setExplain(List.of(explain));

        LiveGameweekResponseDto response = new LiveGameweekResponseDto();
        response.setElements(List.of(element));

        when(gameweekRepository.findById(gwId)).thenReturn(Optional.of(gw));
        when(fplApiClient.getLiveGameweekData(gwId)).thenReturn(response);
        when(playerRepository.findAll()).thenReturn(List.of(player));
        when(fixtureRepository.findByGameweek(gwId)).thenReturn(List.of(fixture));
        when(logRepository.findAllByGameweekIdAndSeason(gwId, season)).thenReturn(List.of());

        syncService.syncEntireGameweek(gwId, season);

        verify(logRepository, never()).findByFplPlayerIdAndFixtureIdAndSeason(anyInt(), anyInt(), anyString());
        verify(playerRepository, never()).findByFplId(anyInt());
        verify(fixtureRepository, never()).findById(anyInt());

        ArgumentCaptor<List<PlayerGameweekLog>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(logRepository).saveAll(savedCaptor.capture());

        assertThat(savedCaptor.getValue()).hasSize(1);
        PlayerGameweekLog created = savedCaptor.getValue().get(0);
        assertThat(created.getPlayer()).isSameAs(player);
        assertThat(created.getFixture()).isSameAs(fixture);
        assertThat(created.getIsHome()).isTrue();
        assertThat(created.getOpponentTeam()).isSameAs(away);
        assertThat(created.getFixtureDifficulty()).isEqualTo(2);
        assertThat(created.getOutcome().getActualTotalPoints()).isEqualTo(6);
    }

    private PlayerGameweekLog buildLog(Player player, Gameweek gw, int fixtureId, double projectedXp) {
        Fixture fixture = new Fixture();
        fixture.setId(fixtureId);

        PlayerGameweekProjection projection = new PlayerGameweekProjection();
        projection.setProjectedXp(projectedXp);

        PlayerGameweekLog log = new PlayerGameweekLog();
        log.setPlayer(player);
        log.setGameweek(gw);
        log.setFixture(fixture);
        log.setProjection(projection);
        return log;
    }
}
