package com.studypal.domain.model.user.student;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;

public record Student(
        UserId id,
        StudentNumber studentNo,
        MajorId majorId,
        DegreeLevel degreeLevel,
        YearOfStudy yearOfStudy,
        String className
) {
    public Student {
        if (id == null) {
            throw new DomainException(DomainErrorCode.INVALID_ID, "Student ID is required");
        }
        if (majorId == null) {
            throw new DomainException(DomainErrorCode.INVALID_ID, "Major ID is required");
        }
        if (studentNo == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Student number is required");
        }
        if (degreeLevel == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Degree level is required");
        }
        if (yearOfStudy == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Year of study is required");
        }
    }
}
