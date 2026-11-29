package dev.chainstitch.api;

import dev.chainstitch.api.annotation.WorkflowInitMethod;
import dev.chainstitch.api.annotation.Step;
import dev.chainstitch.api.annotation.WorkflowDefinition;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowEngineTest {

    @WorkflowDefinition("echo-workflow")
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

    @Test
    void startsAndCompletesAThreeStepWorkflow() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:engine;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");

        EchoImpl.calls = 0;
        WorkflowEngine engine = WorkflowEngine.builder(dataSource)
                .registerWorkflow(EchoWorkflow.class, EchoImpl::new)
                .build();
        engine.start();

        String id = engine.newWorkflowStub(EchoWorkflow.class).run("x");
        WorkflowStatus status = engine.getWorkflow(UUID.fromString(id));

        assertThat(status.status()).isEqualTo("COMPLETED");
        assertThat(status.workflowType()).isEqualTo("echo-workflow");
        assertThat(status.outputJson()).isEqualTo("\"x-1-2-3\"");
        assertThat(EchoImpl.calls).isEqualTo(3);
    }
}
