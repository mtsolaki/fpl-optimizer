package com.fploptimizer.backend.service.sync;

import com.fploptimizer.backend.client.FplApiClient;
import com.fploptimizer.backend.dto.FixtureDto;
import com.fploptimizer.backend.dto.FplStaticResponseDto;
import com.fploptimizer.backend.dto.PlayerDto;
import com.fploptimizer.backend.entity.Fixture;
import com.fploptimizer.backend.entity.Player;
import com.fploptimizer.backend.entity.Position;
import com.fploptimizer.backend.entity.Team;
import com.fploptimizer.backend.mapper.PlayerMapper;
import com.fploptimizer.backend.repository.FixtureRepository;
import com.fploptimizer.backend.repository.GameweekRepository;
import com.fploptimizer.backend.repository.PlayerRepository;
import com.fploptimizer.backend.repository.TeamRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FplDataSyncServiceTest {

    @Mock
    private TeamRepository teamRepository;

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private FixtureRepository fixtureRepository;

    @Mock
    private PlayerMapper playerMapper;

    @Mock
    private GameweekRepository gameweekRepository;

    @Mock
    private FplApiClient fplApiClient;

    @InjectMocks
    private FplDataSyncService syncService;

    @Test
    @DisplayName("syncPlayers should skip elements with unsupported element_type and save valid players")
    void syncPlayersShouldSkipUnsupportedElementTypes() {
        PlayerDto validDto = new PlayerDto();
        validDto.setId(1);
        validDto.setWebName("Valid MID");
        validDto.setPosition(3);
        validDto.setTeamId(10);

        PlayerDto managerDto = new PlayerDto();
        managerDto.setId(2);
        managerDto.setWebName("Manager");
        managerDto.setPosition(5);
        managerDto.setTeamId(10);

        PlayerDto nullTypeDto = new PlayerDto();
        nullTypeDto.setId(3);
        nullTypeDto.setWebName("Unknown");
        nullTypeDto.setPosition(null);
        nullTypeDto.setTeamId(10);

        FplStaticResponseDto response = new FplStaticResponseDto();
        response.setPlayers(List.of(validDto, managerDto, nullTypeDto));

        Team team = new Team();
        team.setId(10);
        Player mappedPlayer = new Player();
        mappedPlayer.setId(1);
        mappedPlayer.setPosition(Position.MID);

        when(teamRepository.getReferenceById(10)).thenReturn(team);
        when(playerMapper.toEntity(validDto, team)).thenReturn(mappedPlayer);

        syncService.syncPlayers(response);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Player>> captor = ArgumentCaptor.forClass(List.class);
        verify(playerRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).containsExactly(mappedPlayer);
    }

    @Test
    @DisplayName("syncFixtures should map Instant kickoffTime from FixtureDto to Fixture")
    void syncFixturesShouldMapInstantKickoffTime() {
        Instant kickoff = Instant.parse("2026-08-15T14:00:00Z");

        FixtureDto dto = new FixtureDto();
        dto.setId(100);
        dto.setGameweek(1);
        dto.setKickoffTime(kickoff);
        dto.setHomeTeamId(1);
        dto.setAwayTeamId(2);
        dto.setHomeTeamDifficulty(3);
        dto.setAwayTeamDifficulty(3);
        dto.setFinished(false);
        dto.setStarted(false);

        Team home = new Team();
        home.setId(1);
        Team away = new Team();
        away.setId(2);

        when(fplApiClient.getFixtures()).thenReturn(new FixtureDto[]{dto});
        when(teamRepository.getReferenceById(1)).thenReturn(home);
        when(teamRepository.getReferenceById(2)).thenReturn(away);

        syncService.syncFixtures();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Fixture>> captor = ArgumentCaptor.forClass(List.class);
        verify(fixtureRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
        assertThat(captor.getValue().get(0).getKickoffTime()).isEqualTo(kickoff);
    }
}
