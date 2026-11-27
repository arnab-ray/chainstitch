package dev.chainstitch.internal.domain;

import java.util.Set;

public enum WorkflowState {
    PENDING,
    RUNNING,
    FINISHED,
    CANCELLED,
    MAX_RETRY_EXHAUSTED,
    ENQUEUED,
    SUSPENDED;

    private static final Set<WorkflowState> activeStates = Set.of(PENDING, RUNNING, ENQUEUED, SUSPENDED);
    private static final Set<WorkflowState> inActiveStates = Set.of(FINISHED, CANCELLED, MAX_RETRY_EXHAUSTED);

    private static boolean isInActiveState(WorkflowState state) {
        return inActiveStates.contains(state);
    }
}
