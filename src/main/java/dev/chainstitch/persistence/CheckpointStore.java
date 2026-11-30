package dev.chainstitch.persistence;

import dev.chainstitch.api.WorkflowState;
import dev.chainstitch.internal.utils.Either;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface CheckpointStore {

    record WorkflowSnapshot(UUID workflowId, String workflowType, WorkflowState status, String inputJson,
                            String outputJson, String error, Instant timeoutAt, int version) {
    }

    Either<CreateWorkflowFailure, WorkflowSnapshot> createWorkflow(UUID workflowId, String workflowType,
                                                                    String inputJson, Instant now,
                                                                    Instant timeoutAt);

    Optional<WorkflowSnapshot> findWorkflow(UUID workflowId);

    void completeWorkflow(UUID workflowId, String outputJson, Instant now, int expectedVersion);

    void failWorkflow(UUID workflowId, String error, Instant now, int expectedVersion);

    void saveStepResult(UUID workflowId, String stepId, int seq, String outputJson, Instant now);

    Optional<String> findStepResult(UUID workflowId, String stepId);
}
