package com.studypal.domain.error;

import com.studypal.error.ErrorCode;

public enum DomainErrorCode implements ErrorCode {
    INVALID_ID,
    INVALID_VALUE,
    INVALID_TIME_RANGE,
    INVALID_STATE_TRANSITION
}

