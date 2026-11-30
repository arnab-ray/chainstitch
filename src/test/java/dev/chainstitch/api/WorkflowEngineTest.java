package dev.chainstitch.api;

import dev.chainstitch.api.annotation.WorkflowInitMethod;
import dev.chainstitch.api.annotation.Step;
import dev.chainstitch.api.annotation.Workflow;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowEngineTest {

    @Workflow("echo-workflow")
    interface EchoWorkflow {
        @WorkflowInitMethod
        String run(String input);
    }

    static class EchoImpl implements EchoWorkflow {
        static int calls;

        @Step("one")
        String one(String input) { calls++; return input + "-1"; }

        @Step("two")
        String two(String input) { calls++; return input + "-2"; }

        @Step("three")
        String three(String input) { calls++; return input + "-3"; }

        public String run(String input) { return three(two(one(input))); }
    }

    @Workflow("slow-workflow")
    interface SlowWorkflow {
        @WorkflowInitMethod
        String run(String input);
    }

    static class SlowImpl implements SlowWorkflow {
        @Step("slow")
        String slow(String input) throws InterruptedException {
            Thread.sleep(300);
            return input;
        }

        public String run(String input) {
            try {
                return slow(input);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    @Workflow("boundary-workflow")
    interface BoundaryWorkflow {
        @WorkflowInitMethod
        String run(String input);
    }

    static class BoundaryImpl implements BoundaryWorkflow {
        static int afterCalls;

        @Step("sleep")
        String sleep(String input) throws InterruptedException {
            Thread.sleep(300);
            return input;
        }

        @Step("after")
        String after(String input) { afterCalls++; return input + "-after"; }

        public String run(String input) {
            try {
                return after(sleep(input));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    @Test
    void startsAndCompletesAThreeStepWorkflow() {
        WorkflowEngine engine = engine(Duration.ofSeconds(30))
                .registerWorkflow(EchoWorkflow.class, EchoImpl::new)
                .build();
        engine.start();

        String id = engine.newWorkflowStub(EchoWorkflow.class).run("x");
        WorkflowDetails status = engine.getWorkflow(UUID.fromString(id));

        assertThat(status.status()).isEqualTo(WorkflowState.COMPLETED);
        assertThat(status.workflowType()).isEqualTo("echo-workflow");
        assertThat(status.outputJson()).isEqualTo("\"x-1-2-3\"");
        assertThat(EchoImpl.calls).isEqualTo(3);
    }

    @Test
    void requiresDefaultTimeout() {
        assertThatThrownBy(() -> WorkflowEngine.builder(dataSource()).build())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("defaultTimeout");
    }

    @Test
    void failsWorkflowWhenDeadlinePasses() {
        JdbcDataSource dataSource = dataSource();
        WorkflowEngine engine = WorkflowEngine.builder(dataSource)
                .defaultTimeout(Duration.ofMillis(50))
                .registerWorkflow(SlowWorkflow.class, SlowImpl::new)
                .build();
        engine.start();

        assertThatThrownBy(() -> engine.newWorkflowStub(SlowWorkflow.class).run("x"))
                .isInstanceOf(WorkflowTimeoutException.class)
                .hasMessageContaining("timed out");

        WorkflowDetails status = engine.getWorkflow(findWorkflowId(dataSource, "slow-workflow"));
        assertThat(status.status()).isEqualTo(WorkflowState.FAILED);
        assertThat(status.error()).contains("timed out");
    }

    @Test
    void failsAtStepBoundaryWhenDeadlinePassesMidWorkflow() {
        BoundaryImpl.afterCalls = 0;
        JdbcDataSource dataSource = dataSource();
        WorkflowEngine engine = WorkflowEngine.builder(dataSource)
                .defaultTimeout(Duration.ofMillis(50))
                .registerWorkflow(BoundaryWorkflow.class, BoundaryImpl::new)
                .build();
        engine.start();

        assertThatThrownBy(() -> engine.newWorkflowStub(BoundaryWorkflow.class).run("x"))
                .isInstanceOf(WorkflowTimeoutException.class);
        assertThat(BoundaryImpl.afterCalls).isZero();
        assertThat(engine.getWorkflow(findWorkflowId(dataSource, "boundary-workflow")).status())
                .isEqualTo(WorkflowState.FAILED);
    }

    private static WorkflowEngine.Builder engine(Duration timeout) {
        return WorkflowEngine.builder(dataSource()).defaultTimeout(timeout);
    }

    private static JdbcDataSource dataSource() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:engine;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");
        return dataSource;
    }

    private static UUID findWorkflowId(JdbcDataSource dataSource, String workflowType) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id FROM workflow WHERE workflow_type = ?")) {
            ps.setString(1, workflowType);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return UUID.fromString(rs.getString(1));
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
