package com.fploptimizer.backend.service.projection.engine;

import com.fploptimizer.backend.entity.Player;
import com.fploptimizer.backend.entity.Position;
import com.fploptimizer.backend.entity.player.PlayerAdvancedMetrics;
import com.fploptimizer.backend.entity.player.PlayerMarketInfo;
import com.fploptimizer.backend.entity.player.PlayerPerformance;
import com.fploptimizer.backend.service.projection.model.LineupDegradation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LineupDegradationEngineTest {

    private LineupDegradationEngine engine;

    @BeforeEach
    void setUp() {
        engine = new LineupDegradationEngine();
    }

    @Test
    @DisplayName("findBaselineStarters should select players with the highest starts over benchwarmers")
    void shouldSelectHighestStartsPlayersAsBaselineStarters() {
        List<Player> squad = new ArrayList<>();

        // 2 Goalkeepers (regular vs bench)
        squad.add(buildPlayer(1, "Bench GKP", Position.GKP, 0, "a", 0.0, 0.0));
        squad.add(buildPlayer(2, "Starter GKP", Position.GKP, 20, "a", 0.0, 0.0));

        // 5 Defenders (3 with 18-20 starts, 1 with 15 starts, 1 with 0 starts)
        squad.add(buildPlayer(3, "Bench DEF", Position.DEF, 0, "a", 0.0, 0.0));
        squad.add(buildPlayer(4, "Starter DEF 1", Position.DEF, 20, "a", 0.05, 0.05));
        squad.add(buildPlayer(5, "Starter DEF 2", Position.DEF, 19, "a", 0.05, 0.05));
        squad.add(buildPlayer(6, "Starter DEF 3", Position.DEF, 18, "a", 0.05, 0.05));
        squad.add(buildPlayer(7, "Starter DEF 4", Position.DEF, 15, "a", 0.05, 0.05));

        // 5 Midfielders (4 regular starters, 1 benchwarmer)
        squad.add(buildPlayer(8, "Bench MID", Position.MID, 0, "a", 0.1, 0.1));
        squad.add(buildPlayer(9, "Starter MID 1", Position.MID, 20, "a", 0.4, 0.3));
        squad.add(buildPlayer(10, "Starter MID 2", Position.MID, 19, "a", 0.3, 0.3));
        squad.add(buildPlayer(11, "Starter MID 3", Position.MID, 17, "a", 0.2, 0.2));
        squad.add(buildPlayer(12, "Starter MID 4", Position.MID, 16, "a", 0.2, 0.2));

        // 3 Forwards (2 regular starters, 1 benchwarmer)
        squad.add(buildPlayer(13, "Bench FWD", Position.FWD, 0, "a", 0.1, 0.1));
        squad.add(buildPlayer(14, "Starter FWD 1", Position.FWD, 20, "a", 0.7, 0.2));
        squad.add(buildPlayer(15, "Starter FWD 2", Position.FWD, 14, "a", 0.5, 0.1));

        List<Player> starters = engine.findBaselineStarters(squad);

        assertThat(starters).hasSize(11);
        assertThat(starters)
                .extracting(Player::getWebName)
                .containsExactlyInAnyOrder(
                        "Starter GKP",
                        "Starter DEF 1", "Starter DEF 2", "Starter DEF 3", "Starter DEF 4",
                        "Starter MID 1", "Starter MID 2", "Starter MID 3", "Starter MID 4",
                        "Starter FWD 1", "Starter FWD 2"
                )
                .doesNotContain("Bench GKP", "Bench DEF", "Bench MID", "Bench FWD");
    }

    @Test
    @DisplayName("calculateDegradation should penalize injured starters and ignore injured benchwarmers")
    void shouldPenalizeInjuredStartersAndIgnoreInjuredBenchwarmers() {
        // Case 1: Only benchwarmers injured -> no degradation
        List<Player> squadWithInjuredBench = buildStandardSquad("a", "a", "i", "i");
        LineupDegradation noPenalty = engine.calculateDegradation(squadWithInjuredBench);

        assertThat(noPenalty.attackFactor()).isEqualTo(1.0);
        assertThat(noPenalty.defenceFactor()).isEqualTo(1.0);

        // Case 2: Regular starting GKP and star FWD injured -> both attack and defense degrade
        List<Player> squadWithInjuredStarters = buildStandardSquad("i", "i", "a", "a");
        LineupDegradation penalized = engine.calculateDegradation(squadWithInjuredStarters);

        assertThat(penalized.attackFactor()).isLessThan(1.0);
        assertThat(penalized.defenceFactor()).isGreaterThan(1.0);
    }

    private List<Player> buildStandardSquad(
            String starterGkpStatus,
            String starterFwdStatus,
            String benchGkpStatus,
            String benchFwdStatus
    ) {
        List<Player> squad = new ArrayList<>();
        squad.add(buildPlayer(1, "Starter GKP", Position.GKP, 20, starterGkpStatus, 0.0, 0.0));
        squad.add(buildPlayer(2, "Bench GKP", Position.GKP, 0, benchGkpStatus, 0.0, 0.0));

        for (int i = 0; i < 4; i++) {
            squad.add(buildPlayer(3 + i, "DEF " + i, Position.DEF, 18, "a", 0.05, 0.05));
        }
        squad.add(buildPlayer(7, "Bench DEF", Position.DEF, 0, "a", 0.0, 0.0));

        for (int i = 0; i < 4; i++) {
            squad.add(buildPlayer(8 + i, "MID " + i, Position.MID, 18, "a", 0.25, 0.25));
        }
        squad.add(buildPlayer(12, "Bench MID", Position.MID, 0, "a", 0.0, 0.0));

        squad.add(buildPlayer(13, "Starter FWD 1", Position.FWD, 20, starterFwdStatus, 0.8, 0.2));
        squad.add(buildPlayer(14, "Starter FWD 2", Position.FWD, 18, "a", 0.4, 0.1));
        squad.add(buildPlayer(15, "Bench FWD", Position.FWD, 0, benchFwdStatus, 0.1, 0.1));
        return squad;
    }

    private Player buildPlayer(
            int id,
            String webName,
            Position position,
            int starts,
            String status,
            double xg90,
            double xa90
    ) {
        PlayerPerformance performance = new PlayerPerformance();
        performance.setStarts(starts);

        PlayerAdvancedMetrics metrics = new PlayerAdvancedMetrics();
        metrics.setExpectedGoalsPer90(xg90);
        metrics.setExpectedAssistsPer90(xa90);

        PlayerMarketInfo marketInfo = new PlayerMarketInfo();
        marketInfo.setChanceOfPlayingThisRound("i".equals(status) ? 0 : 100);

        Player player = new Player();
        player.setId(id);
        player.setCode(id * 10);
        player.setWebName(webName);
        player.setPosition(position);
        player.setStatus(status);
        player.setPerformance(performance);
        player.setAdvancedMetrics(metrics);
        player.setMarketInfo(marketInfo);
        return player;
    }
}
