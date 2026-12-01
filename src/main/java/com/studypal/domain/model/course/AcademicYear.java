package com.studypal.domain.model.course;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record AcademicYear(int startYear) {
    public AcademicYear {
        if (startYear <= 0 || startYear == Integer.MAX_VALUE) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE,
                    "Academic start year must be positive and allow a following year");
        }
    }

    public int endYear() {
        return startYear + 1;
    }
}
