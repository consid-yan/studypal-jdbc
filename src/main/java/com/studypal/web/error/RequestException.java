package com.studypal.web.error;

import com.studypal.error.StudyPalException;

public final class RequestException extends StudyPalException {
    public RequestException(RequestErrorCode code, String message) {
        super(code, message);
    }

    public RequestException(RequestErrorCode code, String message, Throwable cause) {
        super(code, message, cause);
    }

    @Override
    public RequestErrorCode code() {
        return (RequestErrorCode) super.code();
    }
}

