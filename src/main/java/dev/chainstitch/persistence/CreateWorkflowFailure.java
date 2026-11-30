package dev.chainstitch.persistence;

import java.util.UUID;

public sealed interface CreateWorkflowFailure {

    record DuplicateEntity(UUID workflowId, String workflowType) implements CreateWorkflowFailure {
    }

    record SqlFailure(String message, Throwable cause) implements CreateWorkflowFailure {
    }
}
