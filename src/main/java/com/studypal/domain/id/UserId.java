package com.studypal.domain.id;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record UserId(long value) {
    public UserId {
        if (value <= 0) {
            throw new DomainException(
                    DomainErrorCode.INVALID_ID,
                    "User ID must be positive"
            );
        }
    }
}