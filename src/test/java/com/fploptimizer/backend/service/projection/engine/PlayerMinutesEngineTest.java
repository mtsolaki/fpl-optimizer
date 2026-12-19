package com.fploptimizer.backend.service.projection.engine;

import com.fploptimizer.backend.entity.Fixture;
import com.fploptimizer.backend.entity.Player;
import com.fploptimizer.backend.entity.PlayerGameweekLog;
import com.fploptimizer.backend.entity.Position;
import com.fploptimizer.backend.entity.player.PlayerGameweekOutcome;
import com.fploptimizer.backend.entity.player.PlayerMarketInfo;
import com.fploptimizer.backend.entity.player.PlayerPerformance;
import com.fploptimizer.backend.service.projection.model.PlayerMinutesResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PlayerMinutesEngineTest {

    private PlayerMinutesEngine engine;

    @BeforeEach
    void setUp() {
        engine = new PlayerMinutesEngine();
    }

    @ParameterizedTest
    @ValueSource(strings = {"u", "i", "s"})
    @DisplayName("Unavailable, injured, and suspended players should return zero minutes even when chanceOfPlaying is null")
    void shouldReturnZeroMinutesForUnavailableStatuses(String status) {
        Player player = buildPlayer(Position.MID, status, null, 10, null, null);

        PlayerMinutesResult result = engine.calculateMinutes(player, List.of());

        assertThat(result.projectedMinutes()).isEqualTo(0.0);
        assertThat(result.startProbability()).isEqualTo(0.0);
        assertThat(result.sixtyPlusProbability()).isEqualTo(0.0);
    }

    @Test
    @DisplayName("Availability discount should be applied only once to projected minutes (not squared)")
    void shouldApplyAvailabilityOnlyOnce() {
        Player doubtfulStarter = buildPlayer(Position.MID, "d", 50, 10, 8.0, 20.0);
        List<PlayerGameweekLog> recentLogs = List.of(
                buildStartedLog(1, 90),
                buildStartedLog(2, 90),
                buildStartedLog(3, 90)
        );

        PlayerMinutesResult result = engine.calculateMinutes(doubtfulStarter, recentLogs);

        // startProbability = 1.0, availability = 0.5 -> finalStartProbability = 0.5
        // rawProjectedMinutes = 1.0 * 82.0 = 82.0 -> projectedMinutes = 82.0 * 0.5 = 41.0 (NOT 20.5)
        assertThat(result.startProbability()).isCloseTo(0.5, within(0.001));
        assertThat(result.projectedMinutes()).isCloseTo(41.0, within(0.001));
    }

    @Test
    @DisplayName("Cold-start with null selectedByPercent and currentPrice should not throw NullPointerException")
    void shouldHandleNullMarketInfoFieldsDuringColdStart() {
        Player player = buildPlayer(Position.MID, "a", 100, 0, null, null);

        PlayerMinutesResult result = engine.calculateMinutes(player, List.of());

        assertThat(result.projectedMinutes()).isBetween(0.0, 90.0);
        assertThat(result.startProbability()).isBetween(0.0, 1.0);
        assertThat(result.sixtyPlusProbability()).isBetween(0.0, 1.0);
    }

    private Player buildPlayer(
            Position position,
            String status,
            Integer chanceOfPlaying,
            int starts,
            Double currentPrice,
            Double selectedByPercent
    ) {
        PlayerPerformance performance = new PlayerPerformance();
        performance.setStarts(starts);

        PlayerMarketInfo marketInfo = new PlayerMarketInfo();
        marketInfo.setChanceOfPlayingThisRound(chanceOfPlaying);
        marketInfo.setCurrentPrice(currentPrice);
        marketInfo.setSelectedByPercent(selectedByPercent);

        Player player = new Player();
        player.setId(1);
        player.setCode(10);
        player.setWebName("Test Player");
        player.setPosition(position);
        player.setStatus(status);
        player.setPerformance(performance);
        player.setMarketInfo(marketInfo);
        return player;
    }

    private PlayerGameweekLog buildStartedLog(int gameweek, int actualMinutes) {
        Fixture fixture = new Fixture();
        fixture.setGameweek(gameweek);

        PlayerGameweekOutcome outcome = new PlayerGameweekOutcome();
        outcome.setWasStarter(true);
        outcome.setActualMinutes(actualMinutes);

        PlayerGameweekLog log = new PlayerGameweekLog();
        log.setFixture(fixture);
        log.setOutcome(outcome);
        return log;
    }
}
