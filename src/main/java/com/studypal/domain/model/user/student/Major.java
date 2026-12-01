package com.studypal.domain.model.user.student;

import com.studypal.domain.id.MajorId;

public record Major(
        MajorId id,
        String name
) {}
