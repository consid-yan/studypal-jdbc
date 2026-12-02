package com.studypal.web.error;

import com.studypal.error.ErrorCode;

public enum RequestErrorCode implements ErrorCode {
    MISSING_PARAMETER,
    INVALID_PARAMETER,
    MALFORMED_REQUEST,
    CSRF_REJECTED,
    HTTPS_REQUIRED,
    ROUTE_NOT_FOUND
}

