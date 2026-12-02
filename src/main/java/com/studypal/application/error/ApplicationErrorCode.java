package com.studypal.application.error;

import com.studypal.error.ErrorCode;

public enum ApplicationErrorCode implements ErrorCode {
    RESOURCE_NOT_FOUND,
    UNAUTHENTICATED,
    ACCESS_DENIED,
    ACCOUNT_DISABLED,
    INVALID_CREDENTIALS,
    DUPLICATE_RESOURCE,
    CONFLICT,
    COURSE_ARCHIVED,
    ALREADY_ENROLLED,
    NOT_ENROLLED,
    PERSISTENCE_FAILURE,
    EXTERNAL_SERVICE_FAILURE,
    PASSWORD_HASHING_FAILURE
}

