package dev.chainstitch.persistence;

import org.flywaydb.core.Flyway;

import javax.sql.DataSource;

public final class DweMigrator {

    private DweMigrator() {
    }

    public static void migrate(DataSource dataSource) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }
}
