package com.studypal.domain.id;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record AssignmentFeedbackId(long value) {
    public AssignmentFeedbackId {
        if (value <= 0) {
            throw new DomainException(DomainErrorCode.INVALID_ID, "Assignment Feedback ID must be positive");
        }
    }
}
