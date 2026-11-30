package dev.chainstitch.internal;

import dev.chainstitch.api.annotation.Step;
import dev.chainstitch.persistence.CheckpointStore;
import dev.chainstitch.persistence.WorkflowMigrator;
import dev.chainstitch.persistence.JdbcCheckpointStore;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ImplProxyFactoryTest {

    static class Service {
        int calls;

        String value(String input) {
            calls++;
            return input + "!";
        }
    }

    static class SampleImpl {
        private final Service service;

        SampleImpl(Service service) {
            this.service = service;
        }

        @Step("echo")
        public String echo(String input) {
            return service.value(input);
        }

        public String run(String input) {
            return echo(input);
        }
    }

    @Test
    void executesStepOnceAndReplaysMemoizedResult() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:proxy;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");
        WorkflowMigrator.migrate(dataSource);

        CheckpointStore store = new JdbcCheckpointStore(dataSource);
        UUID workflowId = UUID.randomUUID();
        Instant deadline = Instant.now().plusSeconds(30);
        assertThat(store.createWorkflow(workflowId, "sample", "{}", Instant.now(), deadline).isRight()).isTrue();

        ImplProxyFactory factory = new ImplProxyFactory(store);
        Service firstService = new Service();
        SampleImpl first = factory.create(SampleImpl.class, new SampleImpl(firstService), workflowId, deadline);

        assertThat(first.run("a")).isEqualTo("a!");
        assertThat(firstService.calls).isEqualTo(1);

        Service secondService = new Service();
        SampleImpl replay = factory.create(SampleImpl.class, new SampleImpl(secondService), workflowId, deadline);

        assertThat(replay.run("a")).isEqualTo("a!");
        assertThat(secondService.calls).isZero();
        assertThat(store.findStepResult(workflowId, "echo")).contains("\"a!\"");
    }
}
