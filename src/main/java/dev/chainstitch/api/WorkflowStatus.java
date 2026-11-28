package dev.chainstitch.api;

import java.util.UUID;

public record WorkflowStatus(UUID id, String workflowType, String status, String outputJson, String error) {
}
