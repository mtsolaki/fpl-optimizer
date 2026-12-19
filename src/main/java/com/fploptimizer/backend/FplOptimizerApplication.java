package com.fploptimizer.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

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
@EnableCaching
@EnableAsync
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
     * Configured with explicit connect/read timeouts and a User-Agent header.
     *
     * @return a configured {@link RestTemplate} instance.
     */
    @Bean
    public RestTemplate restTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));

        RestTemplate restTemplate = new RestTemplate(factory);
        restTemplate.getInterceptors().add((request, body, execution) -> {
            request.getHeaders().set(HttpHeaders.USER_AGENT, "fpl-optimizer/1.0");
            return execution.execute(request, body);
        });
        return restTemplate;
    }
}