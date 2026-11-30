package dev.chainstitch.api;

import java.time.Instant;

public final class WorkflowTimeoutException extends RuntimeException {

    public WorkflowTimeoutException(Instant deadline) {
        super("Workflow timed out at " + deadline);
    }
}
