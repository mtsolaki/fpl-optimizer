package com.fploptimizer.backend.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("handleNotFound should return 404 with fallback message when exception message is null")
    void handleNotFoundWithNullMessage() {
        ResponseEntity<Map<String, Object>> response = handler.handleNotFound(new NoSuchElementException());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("status")).isEqualTo(404);
        assertThat(response.getBody().get("error")).isEqualTo("Not Found");
        assertThat(response.getBody().get("message")).isEqualTo("Requested resource was not found.");
    }

    @Test
    @DisplayName("handleNotFound should preserve non-null exception message")
    void handleNotFoundWithMessage() {
        ResponseEntity<Map<String, Object>> response = handler.handleNotFound(new NoSuchElementException("Team missing"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("message")).isEqualTo("Team missing");
    }

    @Test
    @DisplayName("handleBadRequest should return 400 with fallback message when exception message is null")
    void handleBadRequestWithNullMessage() {
        ResponseEntity<Map<String, Object>> response = handler.handleBadRequest(new IllegalArgumentException());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("status")).isEqualTo(400);
        assertThat(response.getBody().get("error")).isEqualTo("Bad Request");
        assertThat(response.getBody().get("message")).isEqualTo("Invalid request parameters.");
    }

    @Test
    @DisplayName("handleBadRequest should preserve non-null exception message")
    void handleBadRequestWithMessage() {
        ResponseEntity<Map<String, Object>> response = handler.handleBadRequest(new IllegalArgumentException("Invalid limit"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("message")).isEqualTo("Invalid limit");
    }
}
