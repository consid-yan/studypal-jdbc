package com.studypal.infrastructure.error;

import com.studypal.error.StudyPalException;

public final class InfrastructureException extends StudyPalException {
    public InfrastructureException(InfrastructureErrorCode code, String message) {
        super(code, message);
    }

    public InfrastructureException(InfrastructureErrorCode code, String message, Throwable cause) {
        super(code, message, cause);
    }

    @Override
    public InfrastructureErrorCode code() {
        return (InfrastructureErrorCode) super.code();
    }
}

