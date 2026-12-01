package com.studypal.domain.error;

import com.studypal.error.StudyPalException;

public final class DomainException extends StudyPalException {
    public DomainException(DomainErrorCode code, String message) {
        super(code, message);
    }

    @Override
    public DomainErrorCode code() {
        return (DomainErrorCode) super.code();
    }
}

