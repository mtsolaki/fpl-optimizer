package com.fploptimizer.backend.controller;

import com.fploptimizer.backend.dto.PlayerGameweekReportDto;
import com.fploptimizer.backend.exception.GlobalExceptionHandler;
import com.fploptimizer.backend.service.GameweekAnalyticsService;
import com.fploptimizer.backend.service.GameweekService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class GameweekAnalyticsControllerTest {

    private MockMvc mockMvc;

    @Mock
    private GameweekAnalyticsService analyticsService;

    @Mock
    private GameweekService gameweekService;

    @InjectMocks
    private GameweekAnalyticsController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/analytics/gameweek?gameweek=7 should return 200 OK")
    void shouldReturnGameweekReport() throws Exception {
        PlayerGameweekReportDto dto = PlayerGameweekReportDto.builder()
                .fplId(1)
                .webName("Saka")
                .projectedXp(6.5)
                .build();
        when(analyticsService.getGameweekPlayerReports(7)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/analytics/gameweek").param("gameweek", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].webName").value("Saka"));
    }

    @Test
    @DisplayName("GET /api/v1/analytics/gameweek should return 400 for out-of-range gameweek")
    void shouldRejectInvalidGameweek() throws Exception {
        mockMvc.perform(get("/api/v1/analytics/gameweek").param("gameweek", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/v1/analytics/gameweek").param("gameweek", "39"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(analyticsService);
    }
}
