package com.studypal.domain.model.user.lecturer;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.Department;

public record Lecturer(
        UserId id,
        EmployeeNumber employeeNo,
        Department department,
        AcademicTitle title,
        String office
) {
    public Lecturer {
        if (id == null) {
            throw new DomainException(DomainErrorCode.INVALID_ID, "Lecturer ID is required");
        }
        if (employeeNo == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Employee number is required");
        }
        if (department == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Department is required");
        }
    }
}
