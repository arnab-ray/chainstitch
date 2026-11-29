package dev.chainstitch.persistence;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JdbcCheckpointStoreTest {

    @Test
    void migratesAndRoundTripsCheckpoints() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:checkpoints;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");

        WorkflowMigrator.migrate(dataSource);
        CheckpointStore store = new JdbcCheckpointStore(dataSource);

        UUID workflowId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        store.createWorkflow(workflowId, "order-workflow", "{\"in\":1}", now);

        assertThat(store.findWorkflow(workflowId))
                .get()
                .extracting(CheckpointStore.WorkflowSnapshot::status)
                .isEqualTo("RUNNING");

        store.saveStepResult(workflowId, "persist-order", 1, "{\"id\":\"o1\"}", now);
        assertThat(store.findStepResult(workflowId, "persist-order")).contains("{\"id\":\"o1\"}");
        assertThat(store.findStepResult(workflowId, "never-ran")).isEmpty();

        store.completeWorkflow(workflowId, "{\"ok\":true}", now);
        assertThat(store.findWorkflow(workflowId))
                .get()
                .satisfies(snapshot -> {
                    assertThat(snapshot.status()).isEqualTo("COMPLETED");
                    assertThat(snapshot.outputJson()).isEqualTo("{\"ok\":true}");
                });
    }
}
