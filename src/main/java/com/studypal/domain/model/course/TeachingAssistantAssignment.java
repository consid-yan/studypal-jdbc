package com.studypal.domain.model.course;

import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;

import java.time.Instant;
import java.util.Objects;

/** The logical identity of an assignment is the pair of course and assistant IDs. */
public record TeachingAssistantAssignment(CourseId courseId, UserId assistantId, Instant assignedAt) {
    public TeachingAssistantAssignment {
        Objects.requireNonNull(courseId, "courseId");
        Objects.requireNonNull(assistantId, "assistantId");
        Objects.requireNonNull(assignedAt, "assignedAt");
    }
}
