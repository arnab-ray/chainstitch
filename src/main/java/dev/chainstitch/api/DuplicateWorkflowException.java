package dev.chainstitch.api;

import java.util.UUID;

public final class DuplicateWorkflowException extends RuntimeException {

    public DuplicateWorkflowException(UUID workflowId, String workflowType) {
        super("Workflow already exists: " + workflowId + " (" + workflowType + ")");
    }
}
