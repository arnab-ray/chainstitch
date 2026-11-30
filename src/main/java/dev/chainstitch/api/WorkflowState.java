package dev.chainstitch.api;

import java.util.Set;

public enum WorkflowState {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED,
    MAX_RETRY_EXHAUSTED,
    ENQUEUED,
    SUSPENDED;

    private static final Set<WorkflowState> activeStates = Set.of(PENDING, RUNNING, ENQUEUED, SUSPENDED);
    private static final Set<WorkflowState> inActiveStates =
            Set.of(COMPLETED, FAILED, CANCELLED, MAX_RETRY_EXHAUSTED);

    private static boolean isInActiveState(WorkflowState state) {
        return inActiveStates.contains(state);
    }
}
