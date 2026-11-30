package dev.chainstitch.persistence;

import dev.chainstitch.api.WorkflowState;
import dev.chainstitch.internal.utils.Either;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ConcurrentModificationException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

public final class JdbcCheckpointStore implements CheckpointStore {

    private final DataSource dataSource;

    public JdbcCheckpointStore(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    @Override
    public Either<CreateWorkflowFailure, WorkflowSnapshot> createWorkflow(
            UUID workflowId, String workflowType, String inputJson, Instant now, Instant timeoutAt) {
        String sql = "INSERT INTO workflow (id, workflow_type, status, input_json, created_at, timeout_at, updated_at) "
                + "VALUES (?, ?, 'RUNNING', ?, ?, ?, ?)";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setObject(1, workflowId);
            ps.setString(2, workflowType);
            ps.setString(3, inputJson);
            ps.setTimestamp(4, Timestamp.from(now));
            ps.setTimestamp(5, Timestamp.from(timeoutAt));
            ps.setTimestamp(6, Timestamp.from(now));
            ps.executeUpdate();
            return Either.right(new WorkflowSnapshot(workflowId, workflowType, WorkflowState.RUNNING,
                    inputJson, null, null, timeoutAt, 0));
        } catch (SQLException e) {
            if (isDuplicateKey(e)) {
                return Either.left(new CreateWorkflowFailure.DuplicateEntity(workflowId, workflowType));
            }
            return Either.left(new CreateWorkflowFailure.SqlFailure("Checkpoint operation failed", e));
        }
    }

    @Override
    public Optional<WorkflowSnapshot> findWorkflow(UUID workflowId) {
        return query("SELECT id, workflow_type, status, input_json, output_json, error, timeout_at, version "
                + "FROM workflow WHERE id = ?", ps -> {
            ps.setObject(1, workflowId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new WorkflowSnapshot(
                        UUID.fromString(rs.getString(1)), rs.getString(2), WorkflowState.valueOf(rs.getString(3)),
                        rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getTimestamp(7).toInstant(), rs.getInt(8)));
            }
        });
    }

    @Override
    public void completeWorkflow(UUID workflowId, String outputJson, Instant now, int expectedVersion) {
        int updated = query("UPDATE workflow SET status = 'COMPLETED', output_json = ?, updated_at = ?, "
                + "version = version + 1 WHERE id = ? AND version = ?", ps -> {
            ps.setString(1, outputJson);
            ps.setTimestamp(2, Timestamp.from(now));
            ps.setObject(3, workflowId);
            ps.setInt(4, expectedVersion);
            return ps.executeUpdate();
        });
        if (updated != 1) {
            throw new ConcurrentModificationException("Workflow " + workflowId
                    + " was modified concurrently (expected version " + expectedVersion + ")");
        }
    }

    @Override
    public void failWorkflow(UUID workflowId, String error, Instant now, int expectedVersion) {
        int updated = query("UPDATE workflow SET status = 'FAILED', error = ?, updated_at = ?, "
                + "version = version + 1 WHERE id = ? AND version = ?", ps -> {
            ps.setString(1, error);
            ps.setTimestamp(2, Timestamp.from(now));
            ps.setObject(3, workflowId);
            ps.setInt(4, expectedVersion);
            return ps.executeUpdate();
        });
        if (updated != 1) {
            throw new ConcurrentModificationException("Workflow " + workflowId
                    + " was modified concurrently (expected version " + expectedVersion + ")");
        }
    }

    @Override
    public void saveStepResult(UUID workflowId, String stepId, int seq, String outputJson, Instant now) {
        execute("INSERT INTO step_checkpoint (workflow_id, step_id, seq, status, output_json, updated_at) "
                + "VALUES (?, ?, ?, 'COMPLETED', ?, ?)", ps -> {
            ps.setObject(1, workflowId);
            ps.setString(2, stepId);
            ps.setInt(3, seq);
            ps.setString(4, outputJson);
            ps.setTimestamp(5, Timestamp.from(now));
            ps.executeUpdate();
        });
    }

    @Override
    public Optional<String> findStepResult(UUID workflowId, String stepId) {
        return query("SELECT output_json FROM step_checkpoint "
                + "WHERE workflow_id = ? AND step_id = ? AND status = 'COMPLETED'", ps -> {
            ps.setObject(1, workflowId);
            ps.setString(2, stepId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.ofNullable(rs.getString(1)) : Optional.empty();
            }
        });
    }

    private static boolean isDuplicateKey(SQLException e) {
        return e instanceof SQLIntegrityConstraintViolationException
                || (e.getSQLState() != null && e.getSQLState().startsWith("23"));
    }

    private void execute(String sql, SqlConsumer action) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            action.accept(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Checkpoint operation failed", e);
        }
    }

    private <T> T query(String sql, SqlFunction<T> action) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            return action.apply(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Checkpoint query failed", e);
        }
    }

    @FunctionalInterface
    private interface SqlConsumer {
        void accept(PreparedStatement ps) throws SQLException;
    }

    @FunctionalInterface
    private interface SqlFunction<T> {
        T apply(PreparedStatement ps) throws SQLException;
    }
}
