package dev.chainstitch.api;

import dev.chainstitch.internal.ImplProxyFactory;
import dev.chainstitch.internal.StubFactory;
import dev.chainstitch.internal.WorkflowRegistry;
import dev.chainstitch.persistence.CheckpointStore;
import dev.chainstitch.persistence.WorkflowMigrator;
import dev.chainstitch.persistence.JdbcCheckpointStore;

import javax.sql.DataSource;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

public final class WorkflowEngine {

    public static Builder builder(DataSource dataSource) {
        return new Builder(dataSource);
    }

    public static final class Builder {
        private final WorkflowEngine engine;

        private Builder(DataSource dataSource) {
            this.engine = new WorkflowEngine(dataSource);
        }

        public Builder registerWorkflow(Class<?> workflowInterface, Supplier<?> factory) {
            engine.registry.register(workflowInterface, factory);
            return this;
        }

        public WorkflowEngine build() {
            return engine;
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

    public WorkflowStatus getWorkflow(UUID workflowId) {
        if (store == null) {
            throw new IllegalStateException("WorkflowEngine.start() must be called before querying status");
        }
        return store.findWorkflow(workflowId)
                .map(s -> new WorkflowStatus(workflowId, s.workflowType(), s.status(), s.outputJson(), s.error()))
                .orElse(null);
    }
}
