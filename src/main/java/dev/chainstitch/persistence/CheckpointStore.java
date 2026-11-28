package dev.chainstitch.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface CheckpointStore {

    record WorkflowSnapshot(String workflowType, String status, String inputJson, String outputJson, String error) {
    }

    void createWorkflow(UUID workflowId, String workflowType, String inputJson, Instant now);

    Optional<WorkflowSnapshot> findWorkflow(UUID workflowId);

    void completeWorkflow(UUID workflowId, String outputJson, Instant now);

    void saveStepResult(UUID workflowId, String stepId, int seq, String outputJson, Instant now);

    Optional<String> findStepResult(UUID workflowId, String stepId);
}
