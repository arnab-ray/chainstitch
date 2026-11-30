package dev.chainstitch.api;

import dev.chainstitch.internal.ImplProxyFactory;
import dev.chainstitch.internal.StubFactory;
import dev.chainstitch.internal.WorkflowRegistry;
import dev.chainstitch.persistence.CheckpointStore;
import dev.chainstitch.persistence.WorkflowMigrator;
import dev.chainstitch.persistence.JdbcCheckpointStore;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

public final class WorkflowEngine {

    public static Builder builder(DataSource dataSource) {
        return new Builder(dataSource);
    }

    public static final class Builder {
        private final WorkflowEngine engine;
        private Duration defaultTimeout;

        private Builder(DataSource dataSource) {
            this.engine = new WorkflowEngine(dataSource);
        }

        public Builder defaultTimeout(Duration timeout) {
            Objects.requireNonNull(timeout, "timeout");
            if (timeout.isZero() || timeout.isNegative()) {
                throw new IllegalArgumentException("defaultTimeout must be positive");
            }
            this.defaultTimeout = timeout;
            return this;
        }

        public Builder registerWorkflow(Class<?> workflowInterface, Supplier<?> factory) {
            requireDefaultTimeout();
            engine.registry.register(workflowInterface, factory, defaultTimeout);
            return this;
        }

        public WorkflowEngine build() {
            requireDefaultTimeout();
            return engine;
        }

        private void requireDefaultTimeout() {
            if (defaultTimeout == null) {
                throw new IllegalStateException("defaultTimeout must be set before registering workflows or building");
            }
        }
    }

    private final DataSource dataSource;
    private final WorkflowRegistry registry = new WorkflowRegistry();
    private CheckpointStore store;
    private StubFactory stubFactory;

    private WorkflowEngine(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    public void start() {
        WorkflowMigrator.migrate(dataSource);
        store = new JdbcCheckpointStore(dataSource);
        stubFactory = new StubFactory(registry, store, new ImplProxyFactory(store));
    }

    public <T> T newWorkflowStub(Class<T> workflowInterface) {
        if (stubFactory == null) {
            throw new IllegalStateException("WorkflowEngine.start() must be called before creating stubs");
        }
        return stubFactory.create(workflowInterface);
    }

    public void replay(UUID workflowId) {
        if (stubFactory == null) {
            throw new IllegalStateException("WorkflowEngine.start() must be called before replaying");
        }
        stubFactory.replay(workflowId);
    }

    public WorkflowDetails getWorkflow(UUID workflowId) {
        if (store == null) {
            throw new IllegalStateException("WorkflowEngine.start() must be called before querying status");
        }
        return store.findWorkflow(workflowId)
                .map(s -> new WorkflowDetails(s.workflowId(), s.workflowType(), s.status(), s.outputJson(), s.error()))
                .orElse(null);
    }
}
