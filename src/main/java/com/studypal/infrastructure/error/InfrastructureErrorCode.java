package com.studypal.infrastructure.error;

import com.studypal.error.ErrorCode;

public enum InfrastructureErrorCode implements ErrorCode {
    DATABASE_UNAVAILABLE,
    PERSISTENCE_FAILURE,
    DATA_INTEGRITY_FAILURE,
    CONFIGURATION_FAILURE,
    EXTERNAL_SERVICE_UNAVAILABLE,
    EXTERNAL_SERVICE_TIMEOUT,
    INVALID_EXTERNAL_RESPONSE
}

