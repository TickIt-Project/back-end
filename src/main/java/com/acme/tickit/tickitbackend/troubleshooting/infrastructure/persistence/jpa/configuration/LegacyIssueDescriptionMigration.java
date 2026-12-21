package com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.configuration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile("render")
public class LegacyIssueDescriptionMigration implements ApplicationRunner {
    private final JdbcClient database;

    public LegacyIssueDescriptionMigration(JdbcClient database) {
        this.database = database;
    }

    @Override
    public void run(ApplicationArguments args) {
        // The old JDBC CLOB mapping stored its object identifier in the TEXT column.
        // Retain the original large objects and only convert references owned by the application role.
        int migrated = database.sql("""
                update tickit.issue_reports as report
                   set description = convert_from(lo_get(legacy.oid), 'UTF8')
                  from pg_catalog.pg_largeobject_metadata as legacy
                 where report.description = legacy.oid::text
                   and legacy.lomowner = current_user::regrole
                """).update();
        log.info("Recovered {} legacy ticket descriptions", migrated);
    }
}
