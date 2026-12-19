package com.fploptimizer.backend.dto.advisor;

import com.fploptimizer.backend.entity.Position;

public record VfmPlayerAggregate(
        Integer playerCode,
        Integer fplId,
        String webName,
        String teamShortName,
        Position position,
        Double currentPrice,
        Double projectedXp,
        Double projectedMinutes,
        String status,
        String news
) {}
