package com.studypal.domain.model.user.lecturer;

import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.Department;

public record Lecturer(
        UserId id,
        EmployeeNumber employeeNo,
        Department department,
        AcademicTitle title,
        String office
) {}
