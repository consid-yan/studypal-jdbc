package com.studypal.domain.model.user.account;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record PasswordHash(String value) {
    public PasswordHash {
        if (value == null || value.isBlank()) {
            throw new DomainException(
                    DomainErrorCode.INVALID_VALUE,
                    "Password hash must not be blank"
            );
        }
    }

    @Override
    public String toString() {
        return "[REDACTED]";
    }
}
