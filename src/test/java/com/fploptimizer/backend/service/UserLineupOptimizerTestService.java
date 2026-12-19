package com.fploptimizer.backend.service;

import com.fploptimizer.backend.client.FplApiClient;
import com.fploptimizer.backend.dto.FplUserPicksResponse;
import com.fploptimizer.backend.dto.advisor.UserLineupResponseDto;
import com.fploptimizer.backend.entity.*;
import com.fploptimizer.backend.entity.player.PlayerGameweekProjection;
import com.fploptimizer.backend.entity.player.PlayerMarketInfo;
import com.fploptimizer.backend.repository.PlayerGameweekLogRepository;
import com.fploptimizer.backend.repository.PlayerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test suite verifying the mathematical lineup optimization algorithm in UserLineupOptimizerService.
 *
 * Validates optimal formation selection among the 8 legal structures, substitute bench hierarchy
 * (goalkeeper priority and descending xP ordering for outfield slots), and the captaincy safety lock.
 *
 * @author Maria Tsolaki
 * @version 1.0
 */
@ExtendWith(MockitoExtension.class)
class UserLineupOptimizerServiceTest {

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private PlayerGameweekLogRepository playerGameweekLogRepository;

    @Mock
    private FplApiClient fplApiClient;

    @InjectMocks
    private UserLineupOptimizerService lineupOptimizerService;

    private List<FplUserPicksResponse.PickItem> mockPicks;
    private List<Player> mockPlayers;
    private List<PlayerGameweekLog> mockLogs;

    /**
     * Constructs a realistic 15-player FPL squad (2 GKP, 5 DEF, 5 MID, 3 FWD) with distinct projection profiles.
     */
    @BeforeEach
    void setUp() {
        mockPicks = new ArrayList<>();
        mockPlayers = new ArrayList<>();
        mockLogs = new ArrayList<>();

        // 2 Goalkeepers
        createMockPlayer(1, 101, "GKP 1", Position.GKP, 5.0, 4.0, 82.0, "a");
        createMockPlayer(2, 102, "GKP 2", Position.GKP, 4.0, 1.0, 0.0, "a");

        // 5 Defenders (xP: 5.0, 4.0, 3.0, 2.0, 1.0)
        for (int i = 1; i <= 5; i++) {
            createMockPlayer(2 + i, 200 + i, "DEF " + i, Position.DEF, 5.0, 6.0 - i, 80.0, "a");
        }

        // 5 Midfielders (xP: 6.0, 5.0, 4.0, 3.0, 2.0)
        for (int i = 1; i <= 5; i++) {
            createMockPlayer(7 + i, 300 + i, "MID " + i, Position.MID, 7.0, 7.0 - i, 80.0, "a");
        }

        // 3 Forwards
        // FWD High-Risk: High xP (9.0) but low minutes (45.0) and status 'd' (should fail safety lock)
        createMockPlayer(13, 401, "FWD High-Risk", Position.FWD, 12.0, 9.0, 45.0, "d");
        // FWD Safe: 8.0 xP, 82 minutes and status 'a' (should be Captain due to Safety Lock)
        createMockPlayer(14, 402, "FWD Safe", Position.FWD, 8.0, 8.0, 82.0, "a");
        // FWD Bench
        createMockPlayer(15, 403, "FWD Bench", Position.FWD, 5.0, 2.0, 60.0, "a");
    }

    /**
     * Helper method to populate test picks, player entities, and gameweek logs.
     *
     * @param fplId   external player ID
     * @param code    unique player code
     * @param name    display name
     * @param pos     pitch position
     * @param price   current market price
     * @param xp      projected expected points
     * @param minutes projected playing time
     * @param status  FPL availability flag
     */
    private void createMockPlayer(int fplId, int code, String name, Position pos,
                                  double price, double xp, double minutes, String status) {
        mockPicks.add(new FplUserPicksResponse.PickItem(fplId, mockPicks.size() + 1, 1, false, false));

        PlayerMarketInfo marketInfo = new PlayerMarketInfo();
        marketInfo.setCurrentPrice(price);
        marketInfo.setNews("");

        Team team = new Team();
        team.setShortName("TEST");

        Player player = new Player();
        player.setId(fplId);
        player.setCode(code);
        player.setWebName(name);
        player.setPosition(pos);
        player.setStatus(status);
        player.setMarketInfo(marketInfo);
        player.setTeam(team);
        mockPlayers.add(player);

        PlayerGameweekProjection projection = new PlayerGameweekProjection();
        projection.setProjectedXp(xp);
        projection.setProjectedMinutes(minutes);

        Gameweek gw = new Gameweek();
        gw.setId(7);

        PlayerGameweekLog log = new PlayerGameweekLog();
        log.setPlayer(player);
        log.setGameweek(gw);
        log.setProjection(projection);
        mockLogs.add(log);
    }

    /**
     * Verifies that the optimizer selects the best starting eleven, correctly sorts the substitute bench,
     * and enforces the captaincy safety lock (rejecting doubtful players with low minutes despite high xP).
     */
    @Test
    @DisplayName("Should select optimal lineup, sort bench correctly, and enforce captaincy safety lock")
    void shouldOptimizeLineupWithSafetyLock() {
        FplUserPicksResponse.EntryHistory history = new FplUserPicksResponse.EntryHistory(
                1,
                0,
                0,
                1000L,
                5L,
                0,
                0
        );

        FplUserPicksResponse picksResponse = new FplUserPicksResponse(history, mockPicks);

        when(fplApiClient.getUserPicks(eq(123), eq(7))).thenReturn(Optional.of(picksResponse));
        when(playerRepository.findByFplIdIn(anyList())).thenReturn(mockPlayers);
        when(playerGameweekLogRepository.findByPlayerCodeInAndGameweekIdAndSeason(anyList(), eq(7), anyString())).thenReturn(mockLogs);

        UserLineupResponseDto result = lineupOptimizerService.optimizeUserLineup(123, 7);

        assertThat(result).isNotNull();
        assertThat(result.starters()).hasSize(11);
        assertThat(result.bench()).hasSize(4);

        // Verify Captaincy Safety Lock:
        // "FWD Safe" should be selected over "FWD High-Risk" due to the 70+ minutes and status 'a' requirements
        assertThat(result.captain()).isNotNull();
        assertThat(result.captain().webName()).isEqualTo("FWD Safe");
        assertThat(result.captain().isCaptain()).isTrue();

        // Verify Vice-Captain selection:
        assertThat(result.viceCaptain()).isNotNull();
        assertThat(result.viceCaptain().webName()).isEqualTo("MID 1");
        assertThat(result.viceCaptain().isViceCaptain()).isTrue();

        // Verify Substitute Bench Ordering:
        // Slot 0: Goalkeeper sub
        assertThat(result.bench().get(0).position()).isEqualTo(Position.GKP);
        assertThat(result.bench().get(0).webName()).isEqualTo("GKP 2");
        assertThat(result.bench().get(0).benchOrder()).isEqualTo(0);

        // Slots 1-3: Outfield substitutes ordered by descending projected xP
        assertThat(result.bench().get(1).benchOrder()).isEqualTo(1);
        assertThat(result.bench().get(2).benchOrder()).isEqualTo(2);
        assertThat(result.bench().get(3).benchOrder()).isEqualTo(3);
        assertThat(result.bench().get(1).projectedXp()).isGreaterThanOrEqualTo(result.bench().get(2).projectedXp());
        assertThat(result.bench().get(2).projectedXp()).isGreaterThanOrEqualTo(result.bench().get(3).projectedXp());
    }

    @Test
    @DisplayName("Should aggregate projected xP and minutes across Double Gameweek fixtures without duplicate key errors")
    void shouldAggregateXpAndMinutesInDoubleGameweek() {
        // Replace FWD Safe's single log with two DGW logs: (5.5 xP, 75 mins) + (4.5 xP, 80 mins)
        Player fwdSafe = mockPlayers.stream()
                .filter(p -> p.getCode() == 402)
                .findFirst()
                .orElseThrow();

        mockLogs.removeIf(l -> l.getPlayer().getCode() == 402);

        Gameweek gw = new Gameweek();
        gw.setId(7);

        PlayerGameweekProjection proj1 = new PlayerGameweekProjection();
        proj1.setProjectedXp(5.5);
        proj1.setProjectedMinutes(75.0);
        PlayerGameweekLog dgwLog1 = new PlayerGameweekLog();
        dgwLog1.setPlayer(fwdSafe);
        dgwLog1.setGameweek(gw);
        dgwLog1.setProjection(proj1);

        PlayerGameweekProjection proj2 = new PlayerGameweekProjection();
        proj2.setProjectedXp(4.5);
        proj2.setProjectedMinutes(80.0);
        PlayerGameweekLog dgwLog2 = new PlayerGameweekLog();
        dgwLog2.setPlayer(fwdSafe);
        dgwLog2.setGameweek(gw);
        dgwLog2.setProjection(proj2);

        mockLogs.add(dgwLog1);
        mockLogs.add(dgwLog2);

        FplUserPicksResponse.EntryHistory history = new FplUserPicksResponse.EntryHistory(
                7, 0, 0, 5L, 1000L, 0, 0
        );
        FplUserPicksResponse picksResponse = new FplUserPicksResponse(history, mockPicks);

        when(fplApiClient.getUserPicks(eq(123), eq(7))).thenReturn(Optional.of(picksResponse));
        when(playerRepository.findByFplIdIn(anyList())).thenReturn(mockPlayers);
        when(playerGameweekLogRepository.findByPlayerCodeInAndGameweekIdAndSeason(anyList(), eq(7), anyString()))
                .thenReturn(mockLogs);

        UserLineupResponseDto result = lineupOptimizerService.optimizeUserLineup(123, 7);

        assertThat(result.captain()).isNotNull();
        assertThat(result.captain().webName()).isEqualTo("FWD Safe");
        assertThat(result.captain().projectedXp()).isEqualTo(10.0);
        assertThat(result.captain().projectedMinutes()).isEqualTo(155.0);
    }

    @Test
    @DisplayName("Should handle null picks list cleanly without crashing")
    void shouldHandleNullPicksList() {
        FplUserPicksResponse picksResponse = new FplUserPicksResponse(null, null);
        when(fplApiClient.getUserPicks(eq(123), eq(7))).thenReturn(Optional.of(picksResponse));

        UserLineupResponseDto result = lineupOptimizerService.optimizeUserLineup(123, 7);

        assertThat(result).isNotNull();
        assertThat(result.starters()).isEmpty();
        assertThat(result.bench()).isEmpty();
        assertThat(result.captain()).isNull();
        assertThat(result.viceCaptain()).isNull();
        assertThat(result.totalProjectedXp()).isEqualTo(0.0);
    }

    @Test
    @DisplayName("Should handle empty resolved squad cleanly without IndexOutOfBoundsException")
    void shouldHandleEmptyResolvedSquad() {
        FplUserPicksResponse picksResponse = new FplUserPicksResponse(null, mockPicks);
        when(fplApiClient.getUserPicks(eq(123), eq(7))).thenReturn(Optional.of(picksResponse));
        when(playerRepository.findByFplIdIn(anyList())).thenReturn(List.of());

        UserLineupResponseDto result = lineupOptimizerService.optimizeUserLineup(123, 7);

        assertThat(result).isNotNull();
        assertThat(result.starters()).isEmpty();
        assertThat(result.bench()).isEmpty();
        assertThat(result.captain()).isNull();
        assertThat(result.viceCaptain()).isNull();
        assertThat(result.totalProjectedXp()).isEqualTo(0.0);
    }

    @Test
    @DisplayName("Should handle null projection and null marketInfo safely")
    void shouldHandleNullProjectionAndNullMarketInfo() {
        mockPlayers.forEach(p -> p.setMarketInfo(null));
        mockLogs.forEach(l -> l.setProjection(null));

        FplUserPicksResponse picksResponse = new FplUserPicksResponse(null, mockPicks);
        when(fplApiClient.getUserPicks(eq(123), eq(7))).thenReturn(Optional.of(picksResponse));
        when(playerRepository.findByFplIdIn(anyList())).thenReturn(mockPlayers);
        when(playerGameweekLogRepository.findByPlayerCodeInAndGameweekIdAndSeason(anyList(), eq(7), anyString()))
                .thenReturn(mockLogs);

        UserLineupResponseDto result = lineupOptimizerService.optimizeUserLineup(123, 7);

        assertThat(result).isNotNull();
        assertThat(result.starters()).hasSize(11);
        assertThat(result.bench()).hasSize(4);
        assertThat(result.totalProjectedXp()).isEqualTo(0.0);
        assertThat(result.starters()).allSatisfy(p -> {
            assertThat(p.currentPrice()).isNull();
            assertThat(p.news()).isNull();
            assertThat(p.projectedXp()).isEqualTo(0.0);
            assertThat(p.projectedMinutes()).isEqualTo(0.0);
        });
    }

    @Test
    @DisplayName("Should compute fallback totalProjectedXp and keep bench empty when fewer than 11 players are available")
    void shouldComputeFallbackXpAndEmptyBenchWhenSquadIncomplete() {
        // 2 GKPs (4.0, 1.0) + 2 DEFs (5.0, 4.0) = 4 players, sum = 14.0, best safe captain = DEF 1 (5.0)
        List<FplUserPicksResponse.PickItem> shortPicks = mockPicks.subList(0, 4);
        List<Player> shortPlayers = mockPlayers.subList(0, 4);
        List<PlayerGameweekLog> shortLogs = mockLogs.subList(0, 4);

        FplUserPicksResponse picksResponse = new FplUserPicksResponse(null, shortPicks);
        when(fplApiClient.getUserPicks(eq(123), eq(7))).thenReturn(Optional.of(picksResponse));
        when(playerRepository.findByFplIdIn(anyList())).thenReturn(shortPlayers);
        when(playerGameweekLogRepository.findByPlayerCodeInAndGameweekIdAndSeason(anyList(), eq(7), anyString()))
                .thenReturn(shortLogs);

        UserLineupResponseDto result = lineupOptimizerService.optimizeUserLineup(123, 7);

        assertThat(result.starters()).hasSize(4);
        assertThat(result.bench()).isEmpty();
        assertThat(result.captain()).isNotNull();
        assertThat(result.captain().webName()).isEqualTo("DEF 1");
        assertThat(result.totalProjectedXp()).isEqualTo(19.0); // 14.0 starters + 5.0 captain bonus
    }

    @Test
    @DisplayName("Should assign benchOrder 1..N to outfield subs when backup goalkeeper is absent")
    void shouldAssignOutfieldBenchOrdersWithoutBackupGoalkeeper() {
        // Remove backup goalkeeper (code 102, fplId 2) -> 14 players: 1 GKP, 5 DEF, 5 MID, 3 FWD
        List<FplUserPicksResponse.PickItem> noBackupGkpPicks = mockPicks.stream()
                .filter(p -> p.elementId() != 2)
                .toList();
        List<Player> noBackupGkpPlayers = mockPlayers.stream()
                .filter(p -> p.getCode() != 102)
                .toList();
        List<PlayerGameweekLog> noBackupGkpLogs = mockLogs.stream()
                .filter(l -> l.getPlayer().getCode() != 102)
                .toList();

        FplUserPicksResponse picksResponse = new FplUserPicksResponse(null, noBackupGkpPicks);
        when(fplApiClient.getUserPicks(eq(123), eq(7))).thenReturn(Optional.of(picksResponse));
        when(playerRepository.findByFplIdIn(anyList())).thenReturn(noBackupGkpPlayers);
        when(playerGameweekLogRepository.findByPlayerCodeInAndGameweekIdAndSeason(anyList(), eq(7), anyString()))
                .thenReturn(noBackupGkpLogs);

        UserLineupResponseDto result = lineupOptimizerService.optimizeUserLineup(123, 7);

        assertThat(result.starters()).hasSize(11);
        assertThat(result.bench()).hasSize(3);
        assertThat(result.bench().get(0).benchOrder()).isEqualTo(1);
        assertThat(result.bench().get(1).benchOrder()).isEqualTo(2);
        assertThat(result.bench().get(2).benchOrder()).isEqualTo(3);
    }

    @Test
    @DisplayName("Should cap sequential pick lookup attempts to MAX_PICK_LOOKUP_ATTEMPTS and throw 404 exception")
    void shouldCapPickLookupAttemptsWhenAllEmpty() {
        when(fplApiClient.getUserPicks(eq(123), anyInt())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> lineupOptimizerService.optimizeUserLineup(123, 38))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("123");

        verify(fplApiClient, times(UserLineupOptimizerService.MAX_PICK_LOOKUP_ATTEMPTS))
                .getUserPicks(eq(123), anyInt());
        verify(fplApiClient).getUserPicks(123, 38);
        verify(fplApiClient).getUserPicks(123, 37);
        verify(fplApiClient).getUserPicks(123, 36);
    }

    @Test
    @DisplayName("Should fall back from GW 7 to GW 6 picks in two calls")
    void shouldFallbackToPreviousGameweekPicks() {
        FplUserPicksResponse picksResponse = new FplUserPicksResponse(null, mockPicks);
        when(fplApiClient.getUserPicks(123, 7)).thenReturn(Optional.empty());
        when(fplApiClient.getUserPicks(123, 6)).thenReturn(Optional.of(picksResponse));
        when(playerRepository.findByFplIdIn(anyList())).thenReturn(mockPlayers);
        when(playerGameweekLogRepository.findByPlayerCodeInAndGameweekIdAndSeason(anyList(), eq(7), anyString()))
                .thenReturn(mockLogs);

        UserLineupResponseDto result = lineupOptimizerService.optimizeUserLineup(123, 7);

        assertThat(result.starters()).hasSize(11);
        verify(fplApiClient).getUserPicks(123, 7);
        verify(fplApiClient).getUserPicks(123, 6);
        verify(fplApiClient, times(2)).getUserPicks(eq(123), anyInt());
    }
}