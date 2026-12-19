package com.fploptimizer.backend.entity.player;

import jakarta.persistence.Embeddable;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
public class PlayerMarketInfo {

    private Double currentPrice;
    private Double selectedByPercent;

    private Integer transfersIn;
    private Integer transfersOut;
    private Integer transfersInGameweek;
    private Integer transfersOutGameweek;

    private Integer chanceOfPlayingThisRound;
    private Integer chanceOfPlayingNextRound;
    private String news;

    private Double epThis;
    private Double epNext;

    public static PlayerMarketInfo copyOf(PlayerMarketInfo source) {
        if (source == null) {
            return null;
        }
        PlayerMarketInfo copy = new PlayerMarketInfo();
        copy.setCurrentPrice(source.getCurrentPrice());
        copy.setSelectedByPercent(source.getSelectedByPercent());
        copy.setTransfersIn(source.getTransfersIn());
        copy.setTransfersOut(source.getTransfersOut());
        copy.setTransfersInGameweek(source.getTransfersInGameweek());
        copy.setTransfersOutGameweek(source.getTransfersOutGameweek());
        copy.setChanceOfPlayingThisRound(source.getChanceOfPlayingThisRound());
        copy.setChanceOfPlayingNextRound(source.getChanceOfPlayingNextRound());
        copy.setNews(source.getNews());
        copy.setEpThis(source.getEpThis());
        copy.setEpNext(source.getEpNext());
        return copy;
    }

}
