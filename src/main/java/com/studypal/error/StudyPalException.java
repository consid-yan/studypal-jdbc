package com.studypal.error;

import java.util.Objects;

public abstract class StudyPalException extends RuntimeException {
    private final ErrorCode code;

    protected StudyPalException(ErrorCode code, String message) {
        super(message);
        this.code = Objects.requireNonNull(code);
    }

    protected StudyPalException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = Objects.requireNonNull(code);
    }

    public ErrorCode code() {
        return code;
    }
}

