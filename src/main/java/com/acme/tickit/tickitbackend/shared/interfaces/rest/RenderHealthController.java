package com.acme.tickit.tickitbackend.shared.interfaces.rest;

import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("render")
public class RenderHealthController {
    private final ApplicationAvailability availability;
    private final JdbcClient database;

    public RenderHealthController(ApplicationAvailability availability, JdbcClient database) {
        this.availability = availability;
        this.database = database;
    }

    @GetMapping("/healthz")
    public ResponseEntity<Void> health() {
        if (availability.getReadinessState() != ReadinessState.ACCEPTING_TRAFFIC) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        try {
            database.sql("select 1").query(Integer.class).single();
            return ResponseEntity.noContent().build();
        } catch (DataAccessException exception) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }
}
