package dev.chainstitch;

import dev.chainstitch.api.WorkflowEngine;
import dev.chainstitch.api.WorkflowState;
import dev.chainstitch.api.WorkflowTimeoutException;
import dev.chainstitch.api.annotation.WorkflowInitMethod;
import dev.chainstitch.api.annotation.Step;
import dev.chainstitch.api.annotation.Workflow;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class P1AcceptanceTest {

    @Workflow("p1-flow")
    interface Flow {
        @WorkflowInitMethod
        String run(String input);
    }

    static class Counter {
        int one;
        int two;
        int three;
    }

    static class FlowImpl implements Flow {
        private final Counter counter;

        FlowImpl(Counter counter) {
            this.counter = counter;
        }

        @Step("one")
        String one(String input) { counter.one++; return input + "-1"; }

        @Step("two")
        String two(String input) { counter.two++; return input + "-2"; }

        @Step("three")
        String three(String input) { counter.three++; return input + "-3"; }

        public String run(String input) { return three(two(one(input))); }
    }

    @Test
    void threeStepWorkflowCompletesAndReplaysFromCheckpoints() {
        JdbcDataSource dataSource = newDataSource("p1-acceptance");
        Counter counter = new Counter();
        WorkflowEngine engine = WorkflowEngine.builder(dataSource)
                .defaultTimeout(Duration.ofSeconds(30))
                .registerWorkflow(Flow.class, () -> new FlowImpl(counter))
                .build();
        engine.start();

        UUID workflowId = UUID.fromString(engine.newWorkflowStub(Flow.class).run("z"));
        assertThat(counter.one).isEqualTo(1);
        assertThat(counter.two).isEqualTo(1);
        assertThat(counter.three).isEqualTo(1);
        assertThat(engine.getWorkflow(workflowId).outputJson()).isEqualTo("\"z-1-2-3\"");

        engine.replay(workflowId);

        assertThat(counter.one).isEqualTo(1);
        assertThat(counter.two).isEqualTo(1);
        assertThat(counter.three).isEqualTo(1);
        assertThat(engine.getWorkflow(workflowId).outputJson()).isEqualTo("\"z-1-2-3\"");
    }

    @Test
    void replayAfterDeadlineFailsEvenWhenFullyMemoized() {
        JdbcDataSource dataSource = newDataSource("p1-timeout-replay");
        Counter counter = new Counter();
        WorkflowEngine engine = WorkflowEngine.builder(dataSource)
                .defaultTimeout(Duration.ofSeconds(30))
                .registerWorkflow(Flow.class, () -> new FlowImpl(counter))
                .build();
        engine.start();

        UUID workflowId = UUID.fromString(engine.newWorkflowStub(Flow.class).run("z"));
        expireDeadline(dataSource, workflowId);

        assertThatThrownBy(() -> engine.replay(workflowId))
                .isInstanceOf(WorkflowTimeoutException.class)
                .hasMessageContaining("timed out");
        assertThat(counter.one).isEqualTo(1);
        assertThat(engine.getWorkflow(workflowId).status()).isEqualTo(WorkflowState.FAILED);
        assertThat(engine.getWorkflow(workflowId).error()).contains("timed out");
    }

    private static JdbcDataSource newDataSource(String name) {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");
        return dataSource;
    }

    private static void expireDeadline(JdbcDataSource dataSource, UUID workflowId) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "UPDATE workflow SET timeout_at = ? WHERE id = ?")) {
            ps.setTimestamp(1, Timestamp.from(Instant.now().minusSeconds(1)));
            ps.setObject(2, workflowId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
