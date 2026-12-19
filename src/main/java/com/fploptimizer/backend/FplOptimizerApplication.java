package com.fploptimizer.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestTemplate;

/**
 * Entry point and main configuration class for the FPL Optimizer Spring Boot backend application.
 * Bootstraps the application context, enables asynchronous scheduled cron tasks for data ingestion
 * and projection pipelines, and configures core shared infrastructure beans such as the HTTP client.
 *
 * @author Maria Tsolaki
 * @version 1.0
 */
@SpringBootApplication
@EnableScheduling
public class FplOptimizerApplication {

    /**
     * Main application entry point launching the Spring Boot execution lifecycle.
     * @param args runtime command-line arguments passed to the application
     */
    public static void main(String[] args) {
        SpringApplication.run(FplOptimizerApplication.class, args);
    }

    /**
     * Exposes a reusable RestTemplate bean used across external HTTP client integrations.
     * Primarily utilized by components interacting with the official Fantasy Premier League REST API.
     *
     * @return a configured {@link RestTemplate} instance.
     */
    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }
}