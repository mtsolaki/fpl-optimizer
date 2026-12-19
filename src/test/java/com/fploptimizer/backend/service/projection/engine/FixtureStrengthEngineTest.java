package com.fploptimizer.backend.service.projection.engine;

import com.fploptimizer.backend.entity.Team;
import com.fploptimizer.backend.service.projection.model.LeagueStandingsSnapshot;
import com.fploptimizer.backend.service.projection.model.MatchContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class FixtureStrengthEngineTest {

    private FixtureStrengthEngine engine;

    @BeforeEach
    void setUp() {
        engine = new FixtureStrengthEngine(new LineupDegradationEngine(), new MatchStakesEngine());
    }

    @Test
    @DisplayName("GW1 with null standings should normalize Elo-scale strengths around 1150 without collapsing lambdas")
    void shouldNormalizeEloStrengthsWhenStandingsAreNull() {
        Team strongHome = buildTeam(1, 1350, 1320);
        Team weakAway = buildTeam(2, 1080, 1050);

        MatchContext context = engine.buildMatchContext(
                1, 1, strongHome, weakAway, List.of(), List.of(), null, null
        );

        // Home: 1.0 + (1350 - 1150) / 500.0 = 1.40 attack, 0.60 clamped to 0.65 defense
        assertThat(context.homeProjection().baseAttackRating()).isCloseTo(1.40, within(0.001));
        assertThat(context.homeProjection().baseDefenseRating()).isCloseTo(0.65, within(0.001));

        // Away: 1.0 + (1050 - 1150) / 500.0 = 0.80 attack, 1.20 defense
        assertThat(context.awayProjection().baseAttackRating()).isCloseTo(0.80, within(0.001));
        assertThat(context.awayProjection().baseDefenseRating()).isCloseTo(1.20, within(0.001));

        assertThat(context.homeProjection().expectedGoals())
                .isGreaterThan(context.awayProjection().expectedGoals())
                .isGreaterThan(0.20)
                .isLessThan(4.50);
        assertThat(context.awayProjection().expectedGoals())
                .isGreaterThan(0.20)
                .isLessThan(4.50);
    }

    @Test
    @DisplayName("matchesPlayed == 0 with extreme Elo strengths should clamp base ratings to [0.65, 1.60]")
    void shouldClampExtremeStrengthsWhenMatchesPlayedIsZero() {
        Team extremeHome = buildTeam(1, 1700, 1700);
        Team extremeAway = buildTeam(2, 700, 700);

        LeagueStandingsSnapshot zeroHome = new LeagueStandingsSnapshot(1, 0, 1, 0, 0, 0, 0, 0, 0);
        LeagueStandingsSnapshot zeroAway = new LeagueStandingsSnapshot(2, 0, 20, 0, 0, 0, 0, 0, 0);

        MatchContext context = engine.buildMatchContext(
                2, 1, extremeHome, extremeAway, List.of(), List.of(), zeroHome, zeroAway
        );

        assertThat(context.homeProjection().baseAttackRating()).isEqualTo(1.60);
        assertThat(context.homeProjection().baseDefenseRating()).isEqualTo(0.65);
        assertThat(context.awayProjection().baseAttackRating()).isEqualTo(0.65);
        assertThat(context.awayProjection().baseDefenseRating()).isEqualTo(1.60);
    }

    @Test
    @DisplayName("Null team strength ratings should default to league average 1150 (1.0 base multipliers)")
    void shouldDefaultNullTeamStrengthsToLeagueAverage() {
        Team home = buildTeam(1, null, null);
        Team away = buildTeam(2, null, null);

        MatchContext context = engine.buildMatchContext(
                3, 1, home, away, List.of(), List.of(), null, null
        );

        assertThat(context.homeProjection().baseAttackRating()).isEqualTo(1.0);
        assertThat(context.homeProjection().baseDefenseRating()).isEqualTo(1.0);
        assertThat(context.awayProjection().baseAttackRating()).isEqualTo(1.0);
        assertThat(context.awayProjection().baseDefenseRating()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Mid-season standings should blend normalized Elo prior with empirical goals per match")
    void shouldBlendNormalizedPriorWithEmpiricalForm() {
        Team home = buildTeam(1, 1250, 1250); // priorAtt = 1.20, priorDef = 0.80
        Team away = buildTeam(2, 1150, 1150); // priorAtt = 1.00, priorDef = 1.00

        // 10 matches played -> Bayesian weight = 10 / (10 + 10) = 0.50
        // Home scored 28 (2.8/match -> empiricalAtt = 2.0), conceded 7 (0.7/match -> empiricalDef = 0.5)
        LeagueStandingsSnapshot homeStandings = new LeagueStandingsSnapshot(1, 25, 1, 10, 28, 7, 0, 10, 20);
        LeagueStandingsSnapshot awayStandings = new LeagueStandingsSnapshot(2, 14, 10, 10, 14, 14, -11, -1, 9);

        MatchContext context = engine.buildMatchContext(
                4, 11, home, away, List.of(), List.of(), homeStandings, awayStandings
        );

        // blendedAtt = 0.5 * 2.0 + 0.5 * 1.20 = 1.60
        assertThat(context.homeProjection().baseAttackRating()).isCloseTo(1.60, within(0.001));
        // blendedDef = 0.5 * 0.5 + 0.5 * 0.80 = 0.65
        assertThat(context.homeProjection().baseDefenseRating()).isCloseTo(0.65, within(0.001));
        assertThat(context.awayProjection().baseAttackRating()).isCloseTo(1.00, within(0.001));
        assertThat(context.awayProjection().baseDefenseRating()).isCloseTo(1.00, within(0.001));
    }

    private Team buildTeam(int id, Integer overallHome, Integer overallAway) {
        Team team = new Team();
        team.setId(id);
        team.setName("Team " + id);
        team.setShortName("T" + id);
        team.setStrengthOverallHome(overallHome);
        team.setStrengthOverallAway(overallAway);
        return team;
    }
}
