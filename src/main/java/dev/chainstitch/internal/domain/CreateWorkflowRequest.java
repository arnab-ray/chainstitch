package dev.chainstitch.internal.domain;

import java.time.Instant;

public record CreateWorkflowRequest(
        String workflowId,
        String workflowClassName,
        String workflowMethodName,
        Instant timeout,
        WorkflowState state,
        Object context) {

    public static CreateWorkflowRequestBuilder builder() {
        return new CreateWorkflowRequestBuilder();
    }

    public static final class CreateWorkflowRequestBuilder {
        private String workflowId;
        private String workflowClassName;
        private String workflowMethodName;
        private Instant timeout;
        private WorkflowState state;
        private Object context;

        public CreateWorkflowRequestBuilder workflowId(String workflowId) {
            this.workflowId = workflowId;
            return this;
        }

        public CreateWorkflowRequestBuilder workflowClassName(String workflowClassName) {
            this.workflowClassName = workflowClassName;
            return this;
        }

        public CreateWorkflowRequestBuilder workflowMethodName(String workflowMethodName) {
            this.workflowMethodName = workflowMethodName;
            return this;
        }

        public CreateWorkflowRequestBuilder timeout(Instant timeout) {
            this.timeout = timeout;
            return this;
        }

        public CreateWorkflowRequestBuilder state(WorkflowState state) {
            this.state = state;
            return this;
        }

        public CreateWorkflowRequestBuilder context(Object context) {
            this.context = context;
            return this;
        }
    }
}
