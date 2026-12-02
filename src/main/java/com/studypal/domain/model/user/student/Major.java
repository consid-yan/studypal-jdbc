package com.studypal.domain.model.user.student;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.MajorId;

public record Major(MajorId id, String name) {
    public Major {
        if (id == null) {
            throw new DomainException(DomainErrorCode.INVALID_ID, "Major ID is required");
        }
        if (name == null || name.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Major name must not be blank");
        }
    }
}
