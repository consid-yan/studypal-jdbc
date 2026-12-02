package com.studypal.application.error;

import com.studypal.error.StudyPalException;

public final class ApplicationException extends StudyPalException {
    public ApplicationException(ApplicationErrorCode code, String message) {
        super(code, message);
    }

    public ApplicationException(ApplicationErrorCode code, String message, Throwable cause) {
        super(code, message, cause);
    }

    @Override
    public ApplicationErrorCode code() {
        return (ApplicationErrorCode) super.code();
    }
}

