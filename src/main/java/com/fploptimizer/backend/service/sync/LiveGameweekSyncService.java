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
import com.fploptimizer.backend.entity.player.PlayerGameweekOutcome;
import com.fploptimizer.backend.repository.FixtureRepository;
import com.fploptimizer.backend.repository.GameweekRepository;
import com.fploptimizer.backend.repository.PlayerGameweekLogRepository;
import com.fploptimizer.backend.repository.PlayerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

/**
 * Service responsible for ingesting live and settled match performance statistics for all players.
 * Fetches actual performance data from the official FPL live gameweek endpoint, updates
 * PlayerGameweekLog entities with realized match outcomes, and calculates prediction discrepancy
 * deltas against projected expected points (xP) for analytics and model backtesting.
 *
 * @author Maria Tsolaki
 * @version 1.0
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LiveGameweekSyncService {

    private final FplApiClient fplApiClient;
    private final PlayerGameweekLogRepository logRepository;
    private final PlayerRepository playerRepository;
    private final FixtureRepository fixtureRepository;
    private final GameweekRepository gameweekRepository;

    private record PlayerFixtureKey(int fplPlayerId, int fixtureId) {}

    /**
     * Synchronizes realized statistics for all active players in a designated gameweek.
     * Pre-loads players, fixtures, and existing logs for the gameweek into maps to eliminate N+1 queries.
     *
     * @param gameweekId the unique identifier of the target gameweek
     * @param season     the competitive season string (e.g., "2026-2027")
     */
    @Transactional
    public void syncEntireGameweek(int gameweekId, String season) {
        // Fail fast before calling external API if Gameweek entity is missing
        Gameweek gameweek = gameweekRepository.findById(gameweekId)
                .orElseThrow(() -> new NoSuchElementException("Gameweek not found with id: " + gameweekId));

        LiveGameweekResponseDto response = fplApiClient.getLiveGameweekData(gameweekId);

        if (response == null || response.getElements() == null) {
            log.warn("No element data found for gameweek: {}", gameweekId);
            return;
        }

        // Pre-load players, fixtures, and existing logs to avoid per-element DB round-trips
        Map<Integer, Player> playersByFplId = playerRepository.findAll().stream()
                .collect(Collectors.toMap(Player::getId, p -> p, (existing, replacement) -> existing));

        Map<Integer, Fixture> fixturesById = fixtureRepository.findByGameweek(gameweekId).stream()
                .collect(Collectors.toMap(Fixture::getId, f -> f, (existing, replacement) -> existing));

        Map<PlayerFixtureKey, PlayerGameweekLog> existingLogsByKey = logRepository
                .findAllByGameweekIdAndSeason(gameweekId, season).stream()
                .filter(l -> l.getPlayer() != null && l.getFixture() != null)
                .collect(Collectors.toMap(
                        l -> new PlayerFixtureKey(l.getPlayer().getId(), l.getFixture().getId()),
                        l -> l,
                        (existing, replacement) -> existing
                ));

        List<PlayerGameweekLog> logsToSave = new ArrayList<>();

        for (LiveElementDto element : response.getElements()) {
            if (element.getExplain() == null || element.getExplain().isEmpty()) {
                continue; // Blank Gameweek for this player
            }

            List<LiveExplainDto> explainEntries = element.getExplain().stream()
                    .filter(ex -> ex != null && ex.getFixtureId() != null)
                    .toList();

            if (explainEntries.isEmpty()) {
                continue;
            }

            int fplPlayerId = element.getId();
            boolean isDoubleGameweek = explainEntries.size() > 1;

            for (LiveExplainDto explainItem : explainEntries) {
                int fixtureId = explainItem.getFixtureId();

                // 1. Find existing log or create a new one from pre-loaded maps (e.g. historical backfill)
                PlayerFixtureKey key = new PlayerFixtureKey(fplPlayerId, fixtureId);
                PlayerGameweekLog logEntry = existingLogsByKey.get(key);
                if (logEntry == null) {
                    logEntry = createNewLog(fplPlayerId, fixtureId, gameweek, season, playersByFplId, fixturesById);
                    if (logEntry != null) {
                        existingLogsByKey.put(key, logEntry);
                    }
                }

                if (logEntry == null) {
                    // Skip safely if player or fixture is not found in database
                    continue;
                }

                // 2. Map incoming statistics to the embedded Outcome (per-fixture breakdown in DGWs)
                if (!isDoubleGameweek) {
                    mapStatsToOutcome(element.getStats(), logEntry);
                } else {
                    mapExplainToOutcome(explainItem, element.getStats(), explainEntries.size(), logEntry);
                }
                logsToSave.add(logEntry);
            }
        }

        // 3. Batch upsert
        if (!logsToSave.isEmpty()) {
            logRepository.saveAll(logsToSave);
            log.info("Successfully persisted {} logs/outcomes for GW {}", logsToSave.size(), gameweekId);
        }
    }

    /**
     * Maps raw live statistics from the FPL API onto the embedded PlayerGameweekOutcome component.
     * Computes the model projection discrepancy delta (Actual Points - Projected xP) if prior
     * projections are present on the log.
     *
     * @param stats incoming live statistics payload
     * @param log   target log entity to update
     */
    private void mapStatsToOutcome(LiveStatsDto stats, PlayerGameweekLog log) {
        if (stats == null) return;

        PlayerGameweekOutcome outcome = log.getOutcome();
        if (outcome == null) {
            outcome = new PlayerGameweekOutcome();
            log.setOutcome(outcome);
        }

        outcome.setWasStarter(stats.getStarts() != null && stats.getStarts() >= 1);
        outcome.setActualMinutes(stats.getMinutes());
        outcome.setActualGoals(stats.getGoalsScored());
        outcome.setActualAssists(stats.getAssists());
        outcome.setActualCleanSheets(stats.getCleanSheets());
        outcome.setActualGoalsConceded(stats.getGoalsConceded());
        outcome.setActualSaves(stats.getSaves());

        outcome.setActualBonus(stats.getBonus());
        outcome.setActualBps(stats.getBps());

        outcome.setActualDefensiveContribution(stats.getDefensiveContribution());

        outcome.setActualYellowCards(stats.getYellowCards());
        outcome.setActualRedCards(stats.getRedCards());
        outcome.setActualPenaltiesMissed(stats.getPenaltiesMissed());
        outcome.setActualPenaltiesSaved(stats.getPenaltiesSaved());

        // Safe double parsing for Opta Advanced Metrics
        outcome.setActualXg(parseDouble(stats.getExpectedGoals()));
        outcome.setActualXa(parseDouble(stats.getExpectedAssists()));
        outcome.setActualXgc(parseDouble(stats.getExpectedGoalsConceded()));

        outcome.setActualTotalPoints(stats.getTotalPoints());

        // Calculate model error: actual - projected
        if (stats.getTotalPoints() != null
                && log.getProjection() != null
                && log.getProjection().getProjectedXp() != null) {
            outcome.setPredictionDelta(stats.getTotalPoints() - log.getProjection().getProjectedXp());
        }
    }

    /**
     * Maps per-fixture explain stats onto the embedded PlayerGameweekOutcome for Double Gameweeks.
     * Pro-rates GW-only Opta/BPS stats by this fixture's share of total GW minutes.
     */
    private void mapExplainToOutcome(
            LiveExplainDto explainItem,
            LiveStatsDto gwStats,
            int fixtureCount,
            PlayerGameweekLog log
    ) {
        PlayerGameweekOutcome outcome = log.getOutcome();
        if (outcome == null) {
            outcome = new PlayerGameweekOutcome();
            log.setOutcome(outcome);
        }

        Map<String, Integer> valuesById = new HashMap<>();
        int totalPoints = 0;

        if (explainItem.getStats() != null) {
            for (LiveExplainDto.ExplainStatDto stat : explainItem.getStats()) {
                if (stat == null || stat.getIdentifier() == null) continue;
                int val = stat.getValue() != null ? stat.getValue() : 0;
                valuesById.merge(stat.getIdentifier(), val, Integer::sum);
                if (stat.getPoints() != null) {
                    totalPoints += stat.getPoints();
                }
            }
        }

        int fixtureMinutes = valuesById.getOrDefault("minutes", 0);
        outcome.setActualMinutes(fixtureMinutes);
        outcome.setActualGoals(valuesById.getOrDefault("goals_scored", 0));
        outcome.setActualAssists(valuesById.getOrDefault("assists", 0));
        outcome.setActualCleanSheets(valuesById.getOrDefault("clean_sheets", 0));
        outcome.setActualGoalsConceded(valuesById.getOrDefault("goals_conceded", 0));
        outcome.setActualSaves(valuesById.getOrDefault("saves", 0));
        outcome.setActualBonus(valuesById.getOrDefault("bonus", 0));
        outcome.setActualDefensiveContribution(valuesById.getOrDefault("defensive_contribution", 0));
        outcome.setActualYellowCards(valuesById.getOrDefault("yellow_cards", 0));
        outcome.setActualRedCards(valuesById.getOrDefault("red_cards", 0));
        outcome.setActualPenaltiesMissed(valuesById.getOrDefault("penalties_missed", 0));
        outcome.setActualPenaltiesSaved(valuesById.getOrDefault("penalties_saved", 0));
        outcome.setActualTotalPoints(totalPoints);

        // Determine whether player started this specific fixture in a DGW
        int totalStarts = (gwStats != null && gwStats.getStarts() != null) ? gwStats.getStarts() : 0;
        boolean wasStarter;
        if (totalStarts >= fixtureCount) {
            wasStarter = true;
        } else if (totalStarts == 0) {
            wasStarter = false;
        } else {
            boolean onlyPlayedThisFixture = fixtureMinutes > 0
                    && gwStats.getMinutes() != null
                    && gwStats.getMinutes().equals(fixtureMinutes);
            wasStarter = fixtureMinutes >= 60 || onlyPlayedThisFixture;
        }
        outcome.setWasStarter(wasStarter);

        // Pro-rate GW-only Opta/BPS stats by minutes share
        if (gwStats != null) {
            int totalGwMinutes = gwStats.getMinutes() != null ? gwStats.getMinutes() : 0;
            double share = totalGwMinutes > 0 ? (double) fixtureMinutes / totalGwMinutes : 0.0;
            outcome.setActualBps(gwStats.getBps() != null ? (int) Math.round(gwStats.getBps() * share) : 0);
            outcome.setActualXg(parseDouble(gwStats.getExpectedGoals()) * share);
            outcome.setActualXa(parseDouble(gwStats.getExpectedAssists()) * share);
            outcome.setActualXgc(parseDouble(gwStats.getExpectedGoalsConceded()) * share);
        }

        // Calculate per-fixture model error: actual - projected
        if (log.getProjection() != null && log.getProjection().getProjectedXp() != null) {
            outcome.setPredictionDelta(totalPoints - log.getProjection().getProjectedXp());
        }
    }

    /**
     * Instantiates a new historical or backfill PlayerGameweekLog when none exists.
     * Captures fixture home/away context, difficulty, and player set-piece responsibilities.
     *
     * @param fplPlayerId unique external FPL player identifier
     * @param fixtureId   target fixture ID
     * @param gameweek    associated gameweek entity
     * @param season      target season identifier
     * @return initialized PlayerGameweekLog or null if required entities are absent
     */
    private PlayerGameweekLog createNewLog(
            int fplPlayerId,
            int fixtureId,
            Gameweek gameweek,
            String season,
            Map<Integer, Player> playersByFplId,
            Map<Integer, Fixture> fixturesById
    ) {
        Player player = playersByFplId.get(fplPlayerId);
        Fixture fixture = fixturesById.get(fixtureId);

        if (player == null || fixture == null) {
            log.warn("Entity not found: player (id: {}) or fixture (id: {})", fplPlayerId, fixtureId);
            return null;
        }

        PlayerGameweekLog newLog = new PlayerGameweekLog();
        newLog.setPlayer(player);
        newLog.setFixture(fixture);
        newLog.setGameweek(gameweek);
        newLog.setSeason(season);

        // Determine home/away context and opponent
        boolean isHome = player.getTeam() != null && fixture.getHomeTeam() != null
                && player.getTeam().getId() == fixture.getHomeTeam().getId();

        newLog.setIsHome(isHome);
        newLog.setOpponentTeam(isHome ? fixture.getAwayTeam() : fixture.getHomeTeam());
        newLog.setFixtureDifficulty(isHome ? fixture.getHomeTeamDifficulty() : fixture.getAwayTeamDifficulty());

        // Snapshot player metadata
        newLog.setStatus(player.getStatus());
        newLog.setPenaltiesOrder(player.getPenaltiesOrder());
        newLog.setDirectFreeKicksOrder(player.getDirectFreeKicksOrder());
        newLog.setCornersAndIndirectFreeKicksOrder(player.getCornersAndIndirectFreeKicksOrder());

        return newLog;
    }

    /**
     * Safely converts string-encoded metric values to Double.
     *
     * @param value the string representation of a floating-point value
     * @return parsed Double value, or 0.0 if unparseable or blank
     */
    private Double parseDouble(String value) {
        if (value == null || value.isBlank()) {
            return 0.0;
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException _) {
            return 0.0;
        }
    }
}