package com.studypal.domain.id;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record AssignmentId(long value) {
    public AssignmentId {
        if (value <= 0) {
            throw new DomainException(
                    DomainErrorCode.INVALID_ID,
                    "Assignment ID must be positive"
            );
        }
    }
}
