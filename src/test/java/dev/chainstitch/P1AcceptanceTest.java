package dev.chainstitch;

import dev.chainstitch.api.WorkflowEngine;
import dev.chainstitch.api.annotation.WorkflowInitMethod;
import dev.chainstitch.api.annotation.Step;
import dev.chainstitch.api.annotation.WorkflowDefinition;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class P1AcceptanceTest {

    @WorkflowDefinition("p1-flow")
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
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:p1-acceptance;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");

        Counter counter = new Counter();
        WorkflowEngine engine = WorkflowEngine.builder(dataSource)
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
}
