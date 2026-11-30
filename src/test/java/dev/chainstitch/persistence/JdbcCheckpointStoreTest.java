package dev.chainstitch.persistence;

import dev.chainstitch.api.WorkflowState;
import dev.chainstitch.internal.utils.Either;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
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
        Either<CreateWorkflowFailure, CheckpointStore.WorkflowSnapshot> created =
                store.createWorkflow(workflowId, "order-workflow", "{\"in\":1}", now, timeoutAt);
        assertThat(created.isRight()).isTrue();
        CheckpointStore.WorkflowSnapshot snapshot = created.getRight();
        assertThat(snapshot.workflowId()).isEqualTo(workflowId);
        assertThat(snapshot.status()).isEqualTo(WorkflowState.RUNNING);
        assertThat(snapshot.timeoutAt()).isEqualTo(timeoutAt);

        assertThat(store.findWorkflow(workflowId))
                .get()
                .satisfies(persisted -> {
                    assertThat(persisted.workflowId()).isEqualTo(workflowId);
                    assertThat(persisted.status()).isEqualTo(WorkflowState.RUNNING);
                    assertThat(persisted.timeoutAt()).isEqualTo(timeoutAt);
                });

        store.saveStepResult(workflowId, "persist-order", 1, "{\"id\":\"o1\"}", now);
        assertThat(store.findStepResult(workflowId, "persist-order")).contains("{\"id\":\"o1\"}");
        assertThat(store.findStepResult(workflowId, "never-ran")).isEmpty();

        store.completeWorkflow(workflowId, "{\"ok\":true}", now, 0);
        assertThat(store.findWorkflow(workflowId))
                .get()
                .satisfies(persisted -> {
                    assertThat(persisted.workflowId()).isEqualTo(workflowId);
                    assertThat(persisted.status()).isEqualTo(WorkflowState.COMPLETED);
                    assertThat(persisted.outputJson()).isEqualTo("{\"ok\":true}");
                    assertThat(persisted.version()).isEqualTo(1);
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
        assertThat(store.createWorkflow(workflowId, "order-workflow", "{}", now, now.plusSeconds(30)).isRight())
                .isTrue();

        store.failWorkflow(workflowId, "timed out", now, 0);

        assertThat(store.findWorkflow(workflowId))
                .get()
                .satisfies(snapshot -> {
                    assertThat(snapshot.workflowId()).isEqualTo(workflowId);
                    assertThat(snapshot.status()).isEqualTo(WorkflowState.FAILED);
                    assertThat(snapshot.error()).isEqualTo("timed out");
                    assertThat(snapshot.version()).isEqualTo(1);
                });
        assertThatThrownBy(() -> store.failWorkflow(workflowId, "again", now, 0))
                .isInstanceOf(ConcurrentModificationException.class);
    }

    @Test
    void returnsDuplicateEntityOnSecondCreate() {
        JdbcDataSource dataSource = newDataSource("checkpoint-duplicate");
        WorkflowMigrator.migrate(dataSource);
        CheckpointStore store = new JdbcCheckpointStore(dataSource);

        UUID workflowId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant timeoutAt = now.plusSeconds(30);
        assertThat(store.createWorkflow(workflowId, "order-workflow", "{}", now, timeoutAt).isRight()).isTrue();

        Either<CreateWorkflowFailure, CheckpointStore.WorkflowSnapshot> duplicate =
                store.createWorkflow(workflowId, "order-workflow", "{\"again\":true}", now, timeoutAt);
        assertThat(duplicate.isLeft()).isTrue();
        assertThat(duplicate.getLeft())
                .isInstanceOfSatisfying(CreateWorkflowFailure.DuplicateEntity.class, failure -> {
                    assertThat(failure.workflowId()).isEqualTo(workflowId);
                    assertThat(failure.workflowType()).isEqualTo("order-workflow");
                });
    }

    @Test
    void returnsSqlFailureInsteadOfThrowing() throws SQLException {
        JdbcDataSource dataSource = newDataSource("checkpoint-sql-failure");
        WorkflowMigrator.migrate(dataSource);
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE workflow CASCADE");
        }

        CheckpointStore store = new JdbcCheckpointStore(dataSource);
        Instant now = Instant.now();
        Either<CreateWorkflowFailure, CheckpointStore.WorkflowSnapshot> result =
                store.createWorkflow(UUID.randomUUID(), "order-workflow", "{}", now, now.plusSeconds(30));
        assertThat(result.isLeft()).isTrue();
        assertThat(result.getLeft())
                .isInstanceOfSatisfying(CreateWorkflowFailure.SqlFailure.class, failure -> {
                    assertThat(failure.message()).contains("Checkpoint operation failed");
                    assertThat(failure.cause()).isInstanceOf(SQLException.class);
                });
    }

    private static JdbcDataSource newDataSource(String name) {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");
        return dataSource;
    }
}
