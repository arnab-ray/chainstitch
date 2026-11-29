package dev.chainstitch.persistence;

import org.flywaydb.core.Flyway;

import javax.sql.DataSource;

public final class WorkflowMigrator {

    private WorkflowMigrator() {
    }

    public static void migrate(DataSource dataSource) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }
}
