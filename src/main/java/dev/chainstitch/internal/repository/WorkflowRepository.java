package dev.chainstitch.internal.repository;

import dev.chainstitch.internal.domain.CreateWorkflowRequest;
import dev.chainstitch.internal.domain.DuplicateEntity;
import dev.chainstitch.internal.domain.UpdateWorkflowRequest;
import dev.chainstitch.internal.domain.WorkFlowDetails;
import dev.chainstitch.internal.utils.Either;

import java.util.Optional;

public interface WorkflowRepository {

    Either<WorkFlowDetails, DuplicateEntity> createWorkFlow(CreateWorkflowRequest request);

    WorkFlowDetails updateWorkFlow(UpdateWorkflowRequest request);

    Optional<WorkFlowDetails> getWorkflow(String workflowId);
}
