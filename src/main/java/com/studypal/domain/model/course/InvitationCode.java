package com.studypal.domain.model.course;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record InvitationCode(String value) {
    public InvitationCode {
        if (value == null || value.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Invitation code must not be blank");
        }
        value = value.strip();
    }
}
