package com.studypal.domain.model.user.student;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record YearOfStudy(int value) {
    public YearOfStudy {
        if (value <= 0) {
            throw new DomainException(
                    DomainErrorCode.INVALID_VALUE,
                    "Year of study must be positive"
            );
        }
    }
}
