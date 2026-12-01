package com.studypal.domain.model.user.admin;

import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.Department;

public record Admin(
        UserId id,
        AdminNumber adminNo,
        Department department,
        String position
) {}
