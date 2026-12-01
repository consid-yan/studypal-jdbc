package com.studypal.domain.model.user.student;

import com.studypal.domain.id.UserId;

public record Student(
        UserId id,
        StudentNumber studentNo,
        Major major,
        DegreeLevel degreeLevel,
        YearOfStudy yearOfStudy,
        String className
) {}
