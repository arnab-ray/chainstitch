package dev.chainstitch.internal.domain;

import java.time.Instant;

public record WorkFlowDetails(
        String workflowId,
        String workflowClassName,
        String workflowMethodName,
        Instant timeout,
        WorkflowState state,
        Object context,
        Integer version,
        Instant createdAt,
        Instant updatedAt) {

    public static WorkFlowDetailsBuilder builder() {
        return new WorkFlowDetailsBuilder();
    }

    public static final class WorkFlowDetailsBuilder {
        private String workflowId;
        private String workflowClassName;
        private String workflowMethodName;
        private Instant timeout;
        private WorkflowState state;
        private Object context;
        private Integer version;
        private Instant createdAt;
        private Instant updatedAt;

        public WorkFlowDetailsBuilder workflowId(String workflowId) {
            this.workflowId = workflowId;
            return this;
        }

        public WorkFlowDetailsBuilder workflowClassName(String workflowClassName) {
            this.workflowClassName = workflowClassName;
            return this;
        }

        public WorkFlowDetailsBuilder workflowMethodName(String workflowMethodName) {
            this.workflowMethodName = workflowMethodName;
            return this;
        }

        public WorkFlowDetailsBuilder timeout(Instant timeout) {
            this.timeout = timeout;
            return this;
        }

        public WorkFlowDetailsBuilder state(WorkflowState state) {
            this.state = state;
            return this;
        }

        public WorkFlowDetailsBuilder context(Object context) {
            this.context = context;
            return this;
        }

        public WorkFlowDetailsBuilder version(Integer version) {
            this.version = version;
            return this;
        }

        public WorkFlowDetailsBuilder createdAt(Instant createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public WorkFlowDetailsBuilder updatedAt(Instant updatedAt) {
            this.updatedAt = updatedAt;
            return this;
        }
    }
}
