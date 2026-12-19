package com.fploptimizer.backend.dto.live;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
/*
    DTO's show the exact formation of the incoming JSON file.
    Used' between the DB and the JSON
 */
@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class LiveExplainDto {

    @JsonProperty("fixture")
    private Integer fixtureId;

    @JsonProperty("stats")
    private List<ExplainStatDto> stats;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExplainStatDto {

        @JsonProperty("identifier")
        private String identifier;

        @JsonProperty("points")
        private Integer points;

        @JsonProperty("value")
        private Integer value;
    }
}