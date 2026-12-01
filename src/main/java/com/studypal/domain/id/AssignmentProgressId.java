package com.studypal.domain.id;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record AssignmentProgressId(long value) {
    public AssignmentProgressId {
        if (value <= 0) {
            throw new DomainException(
                    DomainErrorCode.INVALID_ID,
                    "Assignment Progress ID must be positive"
            );
        }
    }
}