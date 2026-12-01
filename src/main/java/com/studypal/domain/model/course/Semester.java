package com.studypal.domain.model.course;

import java.util.Objects;

public record Semester(AcademicYear academicYear, Term term) {
    public Semester {
        Objects.requireNonNull(academicYear, "academicYear");
        Objects.requireNonNull(term, "term");
    }
}
