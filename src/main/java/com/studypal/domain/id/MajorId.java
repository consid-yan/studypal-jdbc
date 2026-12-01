package com.studypal.domain.id;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record MajorId(long value) {
    public MajorId {
        if (value <= 0) {
            throw new DomainException(
                    DomainErrorCode.INVALID_ID,
                    "Major ID must be positive"
            );
        }
    }
}
