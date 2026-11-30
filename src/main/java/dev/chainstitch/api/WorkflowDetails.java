package dev.chainstitch.api;

import java.util.UUID;

public record WorkflowDetails(UUID id, String workflowType, WorkflowState status, String outputJson, String error) {
}
