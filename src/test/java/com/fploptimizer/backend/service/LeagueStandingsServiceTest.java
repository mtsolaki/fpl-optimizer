package com.fploptimizer.backend.service;

import com.fploptimizer.backend.entity.Fixture;
import com.fploptimizer.backend.entity.Team;
import com.fploptimizer.backend.repository.FixtureRepository;
import com.fploptimizer.backend.repository.TeamRepository;
import com.fploptimizer.backend.service.projection.model.LeagueStandingsSnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeagueStandingsServiceTest {

    @Mock
    private TeamRepository teamRepository;

    @Mock
    private FixtureRepository fixtureRepository;

    @InjectMocks
    private LeagueStandingsService leagueStandingsService;

    @Test
    @DisplayName("calculateStandingsUpToGameweek should skip fixtures with null teams, null scores, or unknown team IDs")
    void shouldHandleNullAndUnknownFixturesSafely() {
        Team teamA = new Team();
        teamA.setId(1);
        Team unknownTeam = new Team();
        unknownTeam.setId(99);

        Fixture nullTeams = new Fixture();
        nullTeams.setHomeTeamScore(1);
        nullTeams.setAwayTeamScore(0);

        Fixture nullScores = new Fixture();
        nullScores.setHomeTeam(teamA);
        nullScores.setAwayTeam(unknownTeam);

        Fixture unknownTeamFixture = new Fixture();
        unknownTeamFixture.setHomeTeam(teamA);
        unknownTeamFixture.setAwayTeam(unknownTeam);
        unknownTeamFixture.setHomeTeamScore(2);
        unknownTeamFixture.setAwayTeamScore(1);

        when(teamRepository.findAll()).thenReturn(List.of(teamA));
        when(fixtureRepository.findByFinishedTrueAndGameweekLessThan(5))
                .thenReturn(List.of(nullTeams, nullScores, unknownTeamFixture));

        Map<Integer, LeagueStandingsSnapshot> result = leagueStandingsService.calculateStandingsUpToGameweek(5);

        assertThat(result).containsKey(1);
        assertThat(result.get(1).points()).isEqualTo(3);
        assertThat(result.get(1).matchesPlayed()).isEqualTo(1);
        assertThat(result).doesNotContainKey(99);
    }

    @Test
    @DisplayName("LeagueStandingsSnapshot should return false when position is null")
    void snapshotShouldHandleNullPosition() {
        LeagueStandingsSnapshot snapshot = new LeagueStandingsSnapshot(
                1, 0, null, 0, 0, 0, 0, 0, 0
        );

        assertThat(snapshot.isInRelegationZone()).isFalse();
        assertThat(snapshot.isInEuropeanSpots()).isFalse();
    }
}
