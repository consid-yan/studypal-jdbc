package com.studypal.domain.model.user.student;

import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;

public record Student(
        UserId id,
        StudentNumber studentNo,
        MajorId majorId,
        DegreeLevel degreeLevel,
        YearOfStudy yearOfStudy,
        String className
) {}
