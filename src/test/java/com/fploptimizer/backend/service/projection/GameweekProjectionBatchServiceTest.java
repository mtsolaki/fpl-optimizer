package com.fploptimizer.backend.service.projection;

import com.fploptimizer.backend.entity.*;
import com.fploptimizer.backend.entity.player.PlayerGameweekProjection;
import com.fploptimizer.backend.entity.player.PlayerMarketInfo;
import com.fploptimizer.backend.repository.FixtureRepository;
import com.fploptimizer.backend.repository.GameweekRepository;
import com.fploptimizer.backend.repository.PlayerGameweekLogRepository;
import com.fploptimizer.backend.repository.PlayerRepository;
import com.fploptimizer.backend.service.projection.model.TeamStrengthProjection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GameweekProjectionBatchServiceTest {

    @Mock
    private GameweekRepository gameweekRepository;

    @Mock
    private FixtureRepository fixtureRepository;

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private PlayerGameweekLogRepository logRepository;

    @Mock
    private FixtureProjectionService fixtureProjectionService;

    @Mock
    private PlayerProjectionService playerProjectionService;

    @InjectMocks
    private GameweekProjectionBatchService batchService;

    @Test
    @DisplayName("Should persist separate logs for each DGW fixture and skip BGW players")
    @SuppressWarnings("unchecked")
    void shouldPersistSeparateLogsForDgwAndSkipBgw() {
        int gwId = 25;
        Gameweek gw = new Gameweek();
        gw.setId(gwId);

        Team dgwTeam = buildTeam(1, "DGW");
        Team opp1 = buildTeam(2, "OP1");
        Team opp2 = buildTeam(3, "OP2");
        Team bgwTeam = buildTeam(4, "BGW");

        // DGW team plays fixture 101 (home) and fixture 102 (away)
        Fixture f1 = buildFixture(101, gwId, dgwTeam, opp1);
        Fixture f2 = buildFixture(102, gwId, opp2, dgwTeam);

        FixtureProjection fp1 = buildFixtureProjection(f1, 1.8, 0.9);
        FixtureProjection fp2 = buildFixtureProjection(f2, 1.1, 1.4);

        Player dgwPlayer = buildPlayer(10, 1001, "DGW Star", dgwTeam);
        PlayerMarketInfo marketInfo = new PlayerMarketInfo();
        marketInfo.setCurrentPrice(8.5);
        marketInfo.setNews("Fit");
        dgwPlayer.setMarketInfo(marketInfo);
        Player bgwPlayer = buildPlayer(20, 2001, "BGW Player", bgwTeam);

        // Pre-existing log for fixture 101 only
        PlayerGameweekLog existingLogF1 = new PlayerGameweekLog();
        existingLogF1.setId(500L);
        existingLogF1.setPlayer(dgwPlayer);
        existingLogF1.setFixture(f1);
        existingLogF1.setGameweek(gw);
        existingLogF1.setSeason("2026-2027");

        PlayerGameweekProjection projF1 = new PlayerGameweekProjection();
        projF1.setProjectedXp(6.2);
        PlayerGameweekProjection projF2 = new PlayerGameweekProjection();
        projF2.setProjectedXp(4.8);

        when(gameweekRepository.findById(gwId)).thenReturn(Optional.of(gw));
        when(fixtureRepository.findByGameweek(gwId)).thenReturn(List.of(f1, f2));
        when(playerRepository.findAll()).thenReturn(List.of(dgwPlayer, bgwPlayer));
        when(fixtureProjectionService.calculateAndPersistProjections(eq(gwId), anyList(), anyList()))
                .thenReturn(List.of(fp1, fp2));
        when(logRepository.findAllSettledLogsUpToGameweek(eq(gwId), anyString())).thenReturn(List.of());
        when(logRepository.findAllByGameweekIdAndSeason(eq(gwId), anyString())).thenReturn(List.of(existingLogF1));

        when(playerProjectionService.calculatePlayerProjection(
                eq(dgwPlayer),
                argThat(ts -> ts != null && Math.abs(ts.expectedGoals() - 1.8) < 0.001),
                anyList()
        )).thenReturn(projF1);

        when(playerProjectionService.calculatePlayerProjection(
                eq(dgwPlayer),
                argThat(ts -> ts != null && Math.abs(ts.expectedGoals() - 1.4) < 0.001),
                anyList()
        )).thenReturn(projF2);

        batchService.runProjectionsForGameweek(gwId);

        // Verify playerRepository.findAll() is loaded only once per GW run
        verify(playerRepository, times(1)).findAll();

        // Verify DGW player evaluated twice (once per fixture), BGW player never evaluated
        verify(playerProjectionService, times(2)).calculatePlayerProjection(eq(dgwPlayer), any(TeamStrengthProjection.class), anyList());
        verify(playerProjectionService, never()).calculatePlayerProjection(eq(bgwPlayer), any(), anyList());

        ArgumentCaptor<List<PlayerGameweekLog>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(logRepository).saveAll(savedCaptor.capture());

        List<PlayerGameweekLog> saved = savedCaptor.getValue();
        assertThat(saved).hasSize(2);
        assertThat(saved)
                .extracting(l -> l.getFixture().getId())
                .containsExactlyInAnyOrder(101, 102);

        PlayerGameweekLog log101 = saved.stream().filter(l -> l.getFixture().getId() == 101).findFirst().orElseThrow();
        PlayerGameweekLog log102 = saved.stream().filter(l -> l.getFixture().getId() == 102).findFirst().orElseThrow();
        assertThat(log101.getId()).isEqualTo(500L);
        assertThat(log101.getProjection().getProjectedXp()).isEqualTo(6.2);
        assertThat(log102.getId()).isNull();
        assertThat(log102.getProjection().getProjectedXp()).isEqualTo(4.8);

        // Verify each log received an independent copy of PlayerMarketInfo
        assertThat(log101.getMarketInfo()).isNotSameAs(marketInfo);
        assertThat(log102.getMarketInfo()).isNotSameAs(marketInfo);
        assertThat(log101.getMarketInfo()).isNotSameAs(log102.getMarketInfo());
        assertThat(log101.getMarketInfo().getCurrentPrice()).isEqualTo(8.5);
        assertThat(log101.getMarketInfo().getNews()).isEqualTo("Fit");
        assertThat(log102.getMarketInfo().getCurrentPrice()).isEqualTo(8.5);
        assertThat(log102.getMarketInfo().getNews()).isEqualTo("Fit");
    }

    private Team buildTeam(int id, String shortName) {
        Team team = new Team();
        team.setId(id);
        team.setShortName(shortName);
        return team;
    }

    private Fixture buildFixture(int id, int gwId, Team home, Team away) {
        Fixture f = new Fixture();
        f.setId(id);
        f.setGameweek(gwId);
        f.setHomeTeam(home);
        f.setAwayTeam(away);
        return f;
    }

    private FixtureProjection buildFixtureProjection(Fixture fixture, double homeLambda, double awayLambda) {
        return FixtureProjection.builder()
                .id(fixture.getId())
                .fixture(fixture)
                .gameweek(fixture.getGameweek())
                .homeTeam(fixture.getHomeTeam())
                .awayTeam(fixture.getAwayTeam())
                .homeBaseAttack(1.0)
                .homeBaseDefense(1.0)
                .homeAttackDegradation(1.0)
                .homeDefenseDegradation(1.0)
                .homeMotivation(1.0)
                .homeFinalAttack(1.0)
                .homeFinalDefense(1.0)
                .homeLambda(homeLambda)
                .homeCleanSheetProb(Math.exp(-awayLambda))
                .awayBaseAttack(1.0)
                .awayBaseDefense(1.0)
                .awayAttackDegradation(1.0)
                .awayDefenseDegradation(1.0)
                .awayMotivation(1.0)
                .awayFinalAttack(1.0)
                .awayFinalDefense(1.0)
                .awayLambda(awayLambda)
                .awayCleanSheetProb(Math.exp(-homeLambda))
                .build();
    }

    private Player buildPlayer(int id, int code, String webName, Team team) {
        Player p = new Player();
        p.setId(id);
        p.setCode(code);
        p.setWebName(webName);
        p.setPosition(Position.MID);
        p.setTeam(team);
        return p;
    }
}
