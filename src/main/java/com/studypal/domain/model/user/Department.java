package com.studypal.domain.model.user;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record Department(String name) {
    public Department {
        if (name == null || name.isBlank()) {
            throw new DomainException(
                    DomainErrorCode.INVALID_VALUE,
                    "Department name must not be blank"
            );
        }
        name = name.strip();
    }
}
