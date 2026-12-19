package com.fploptimizer.backend.repository;

import com.fploptimizer.backend.dto.advisor.VfmPlayerAggregate;
import com.fploptimizer.backend.entity.Fixture;
import com.fploptimizer.backend.entity.Player;
import com.fploptimizer.backend.entity.PlayerGameweekLog;
import com.fploptimizer.backend.entity.Position;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface PlayerGameweekLogRepository extends JpaRepository<PlayerGameweekLog, Long> {

    Optional<PlayerGameweekLog> findByPlayerAndFixtureAndSeason(Player player, Fixture fixture, String season);

    // Finds logs connectingIds
    @Query("""
        SELECT log FROM PlayerGameweekLog log
        WHERE log.player.id = :fplPlayerId
          AND log.fixture.id = :fixtureId
          AND log.season = :season
    """)
    Optional<PlayerGameweekLog> findByFplPlayerIdAndFixtureIdAndSeason(
            @Param("fplPlayerId") int fplPlayerId,
            @Param("fixtureId") int fixtureId,
            @Param("season") String season
    );

    @Query("""
    SELECT log FROM PlayerGameweekLog log
    JOIN FETCH log.player p
    WHERE p.code IN :playerCodes
      AND log.gameweek.id = :gameweekId
      AND log.season = :season
""")
    List<PlayerGameweekLog> findByPlayerCodeInAndGameweekIdAndSeason(
            @Param("playerCodes") List<Integer> playerCodes,
            @Param("gameweekId") Integer gameweekId,
            @Param("season") String season
    );

    Optional<List<PlayerGameweekLog>> findByPlayerId(Integer fplPlayerId);

    @Query("""
    SELECT DISTINCT l.gameweek.id
    FROM PlayerGameweekLog l
    WHERE l.outcome.actualTotalPoints IS NOT NULL
      AND l.season = :season
""")
    Set<Integer> findSettledGameweekIds(@Param("season") String season);

    @Query("""
    SELECT l FROM PlayerGameweekLog l
    WHERE l.outcome.actualTotalPoints IS NOT NULL
      AND l.gameweek.id < :upcomingGwId
      AND l.season = :season
""")
    List<PlayerGameweekLog> findAllSettledLogsUpToGameweek(
            @Param("upcomingGwId") int upcomingGwId,
            @Param("season") String season
    );

    @Query("""
    SELECT log FROM PlayerGameweekLog log
    JOIN FETCH log.player p
    LEFT JOIN FETCH p.team
    WHERE log.gameweek.id = :gameweekId
      AND log.season = :season
      AND log.projection.projectedXp IS NOT NULL
""")
    List<PlayerGameweekLog> findAllByGameweekIdWithPlayer(
            @Param("gameweekId") int gameweekId,
            @Param("season") String season
    );

    @Query("""
        SELECT new com.fploptimizer.backend.dto.advisor.VfmPlayerAggregate(
            p.code,
            p.id,
            p.webName,
            t.shortName,
            p.position,
            p.marketInfo.currentPrice,
            SUM(log.projection.projectedXp),
            SUM(log.projection.projectedMinutes),
            p.status,
            p.marketInfo.news
        )
        FROM PlayerGameweekLog log
        JOIN log.player p
        LEFT JOIN p.team t
        WHERE log.gameweek.id = :gameweekId
          AND log.season = :season
          AND log.projection.projectedXp IS NOT NULL
          AND log.projection.projectedMinutes IS NOT NULL
          AND p.marketInfo.currentPrice IS NOT NULL
          AND p.marketInfo.currentPrice > 0.0
          AND (p.status IS NULL OR LOWER(p.status) = 'a')
          AND (:position IS NULL OR p.position = :position)
          AND (:maxPrice IS NULL OR p.marketInfo.currentPrice <= :maxPrice)
        GROUP BY p.code, p.id, p.webName, t.shortName, p.position,
                 p.marketInfo.currentPrice, p.status, p.marketInfo.news
        HAVING SUM(log.projection.projectedMinutes) >= :minMinutes
        ORDER BY (SUM(log.projection.projectedXp) / p.marketInfo.currentPrice) DESC
    """)
    List<VfmPlayerAggregate> findTopVfmPlayers(
            @Param("gameweekId") int gameweekId,
            @Param("season") String season,
            @Param("position") Position position,
            @Param("maxPrice") Double maxPrice,
            @Param("minMinutes") double minMinutes,
            Pageable pageable
    );

    @Query("""
        SELECT DISTINCT l.gameweek.id
        FROM PlayerGameweekLog l
        WHERE l.projection.projectedXp IS NOT NULL
          AND l.season = :season
    """)
    Set<Integer> findGameweekIdsWithProjections(@Param("season") String season);

    @Query("""
    SELECT log FROM PlayerGameweekLog log
    JOIN FETCH log.player p
    JOIN FETCH log.fixture f
    WHERE log.gameweek.id = :gameweekId
      AND log.season = :season
""")
    List<PlayerGameweekLog> findAllByGameweekIdAndSeason(
            @Param("gameweekId") int gameweekId,
            @Param("season") String season
    );

}
