package com.fploptimizer.backend.service;

import com.fploptimizer.backend.dto.advisor.VfmPlayerAggregate;
import com.fploptimizer.backend.dto.advisor.VfmPlayerDto;
import com.fploptimizer.backend.entity.Position;
import com.fploptimizer.backend.repository.PlayerGameweekLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Service calculating Value-For-Money (VFM) efficiency metrics across registered FPL players.
 * Ranks market options based on points generated per unit of investment (projected xP / cost in £M),
 * applying safety and playing-time filters to isolate budget enablers and high-efficiency differentials.
 *
 * @author Maria Tsolaki
 * @version 1.0
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PlayerVfmService {

    private final PlayerGameweekLogRepository playerGameweekLogRepository;

    @Value("${fpl.current-season:2026-2027}")
    private String currentSeason = "2026-2027";

    /**
     * Resolves the top-ranked players by Value For Money (VFM) efficiency for a given gameweek.
     * Pushes filtering, DGW aggregation, ordering, and limit bounding into the database query.
     *
     * @param gameweek   target gameweek identifier
     * @param position   optional tactical position filter (null allows all positions)
     * @param maxPrice   optional maximum price ceiling in millions (null disables price ceiling)
     * @param minMinutes minimum expected playing minutes required for qualification
     * @param limit      maximum number of top players to return (clamped to [1, 100])
     * @return ordered list of top VfmPlayerDto candidates
     */
    @Transactional(readOnly = true)
    public List<VfmPlayerDto> getTopVfmPlayers(
            int gameweek,
            Position position,
            Double maxPrice,
            double minMinutes,
            int limit
    ) {
        int safeLimit = Math.clamp(limit, 1, 100);
        List<VfmPlayerAggregate> aggregates = playerGameweekLogRepository.findTopVfmPlayers(
                gameweek,
                currentSeason,
                position,
                maxPrice,
                minMinutes,
                PageRequest.of(0, safeLimit)
        );

        if (aggregates == null || aggregates.isEmpty()) {
            return List.of();
        }

        return aggregates.stream()
                .filter(agg -> agg != null
                        && agg.projectedXp() != null
                        && agg.projectedMinutes() != null
                        && agg.currentPrice() != null
                        && agg.currentPrice() > 0.0)
                .map(this::mapToVfmDto)
                .toList();
    }

    /**
     * Maps an aggregated VFM projection row to a VfmPlayerDto, computing the VFM score rounded to 3 decimal places.
     *
     * @param agg the aggregated query result
     * @return mapped VfmPlayerDto record
     */
    private VfmPlayerDto mapToVfmDto(VfmPlayerAggregate agg) {
        double price = agg.currentPrice();
        double xp = agg.projectedXp();
        double minutes = agg.projectedMinutes();
        double vfm = Math.round((xp / price) * 1000.0) / 1000.0; // 3 decimal places

        return VfmPlayerDto.builder()
                .playerCode(agg.playerCode())
                .fplId(agg.fplId())
                .webName(agg.webName())
                .teamShortName(agg.teamShortName())
                .position(agg.position())
                .currentPrice(price)
                .projectedXp(xp)
                .projectedMinutes(minutes)
                .vfmScore(vfm)
                .status(agg.status())
                .news(agg.news())
                .build();
    }
}