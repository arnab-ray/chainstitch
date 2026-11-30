package dev.chainstitch.internal;

import dev.chainstitch.api.WorkflowTimeoutException;
import dev.chainstitch.persistence.CheckpointStore;
import dev.chainstitch.serde.JsonSerde;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public final class StepInvoker {

    @FunctionalInterface
    public interface StepBody<T> {
        T execute() throws Throwable;
    }

    private final CheckpointStore store;
    private final JsonSerde serde;
    private final UUID workflowId;
    private final Instant deadline;
    private final AtomicInteger seq = new AtomicInteger();

    public StepInvoker(CheckpointStore store, JsonSerde serde, UUID workflowId, Instant deadline) {
        this.store = store;
        this.serde = serde;
        this.workflowId = workflowId;
        this.deadline = deadline;
    }

    public <T> T execute(String stepId, Class<T> returnType, StepBody<T> body) {
        checkDeadline();
        Optional<String> memoized = store.findStepResult(workflowId, stepId);
        if (memoized.isPresent()) {
            return serde.fromJson(memoized.get(), returnType);
        }

        T result;
        try {
            result = body.execute();
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("Step '" + stepId + "' failed", e);
        }

        store.saveStepResult(workflowId, stepId, seq.incrementAndGet(), serde.toJson(result), Instant.now());
        return result;
    }

    private void checkDeadline() {
        if (!Instant.now().isBefore(deadline)) {
            throw new WorkflowTimeoutException(deadline);
        }
    }
}
