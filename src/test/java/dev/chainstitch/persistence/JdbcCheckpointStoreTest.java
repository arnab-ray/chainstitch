package dev.chainstitch.persistence;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ConcurrentModificationException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdbcCheckpointStoreTest {

    @Test
    void migratesAndRoundTripsCheckpoints() {
        JdbcDataSource dataSource = newDataSource("checkpoints");
        WorkflowMigrator.migrate(dataSource);
        CheckpointStore store = new JdbcCheckpointStore(dataSource);

        UUID workflowId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant timeoutAt = now.plusSeconds(30);
        store.createWorkflow(workflowId, "order-workflow", "{\"in\":1}", now, timeoutAt);

        assertThat(store.findWorkflow(workflowId))
                .get()
                .satisfies(snapshot -> {
                    assertThat(snapshot.status()).isEqualTo("RUNNING");
                    assertThat(snapshot.timeoutAt()).isEqualTo(timeoutAt);
                });

        store.saveStepResult(workflowId, "persist-order", 1, "{\"id\":\"o1\"}", now);
        assertThat(store.findStepResult(workflowId, "persist-order")).contains("{\"id\":\"o1\"}");
        assertThat(store.findStepResult(workflowId, "never-ran")).isEmpty();

        store.completeWorkflow(workflowId, "{\"ok\":true}", now, 0);
        assertThat(store.findWorkflow(workflowId))
                .get()
                .satisfies(snapshot -> {
                    assertThat(snapshot.status()).isEqualTo("COMPLETED");
                    assertThat(snapshot.outputJson()).isEqualTo("{\"ok\":true}");
                    assertThat(snapshot.version()).isEqualTo(1);
                });

        assertThatThrownBy(() -> store.completeWorkflow(workflowId, "{\"ok\":false}", now, 0))
                .isInstanceOf(ConcurrentModificationException.class)
                .hasMessageContaining("expected version 0");
    }

    @Test
    void failsWorkflowWithVersionCheck() {
        JdbcDataSource dataSource = newDataSource("checkpoint-failure");
        WorkflowMigrator.migrate(dataSource);
        CheckpointStore store = new JdbcCheckpointStore(dataSource);

        UUID workflowId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        store.createWorkflow(workflowId, "order-workflow", "{}", now, now.plusSeconds(30));

        store.failWorkflow(workflowId, "timed out", now, 0);

        assertThat(store.findWorkflow(workflowId))
                .get()
                .satisfies(snapshot -> {
                    assertThat(snapshot.status()).isEqualTo("FAILED");
                    assertThat(snapshot.error()).isEqualTo("timed out");
                    assertThat(snapshot.version()).isEqualTo(1);
                });
        assertThatThrownBy(() -> store.failWorkflow(workflowId, "again", now, 0))
                .isInstanceOf(ConcurrentModificationException.class);
    }

    private static JdbcDataSource newDataSource(String name) {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");
        return dataSource;
    }
}
