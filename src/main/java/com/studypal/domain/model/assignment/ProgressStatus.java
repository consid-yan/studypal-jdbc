package com.studypal.domain.model.assignment;

public enum ProgressStatus {
    NOT_STARTED,
    IN_PROGRESS,
    BLOCKED,
    COMPLETED;

    public boolean isCompleted() {
        return this == COMPLETED;
    }

    public boolean needsAttention() {
        return this == BLOCKED;
    }
}
