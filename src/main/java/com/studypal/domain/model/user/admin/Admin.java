package com.studypal.domain.model.user.admin;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.Department;

public record Admin(
        UserId id,
        AdminNumber adminNo,
        Department department,
        String position
) {
    public Admin {
        if (id == null) {
            throw new DomainException(DomainErrorCode.INVALID_ID, "Admin ID is required");
        }
        if (adminNo == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Admin number is required");
        }
        if (department == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Department is required");
        }
    }
}
