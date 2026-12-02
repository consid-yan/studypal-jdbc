package com.studypal.application.assignment.query;

import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.ProgressStatus;

import java.time.Instant;
import java.util.Optional;

/** A student's formal assignment status and deadline details. */
public record StudentAssignmentSummary(
        AssignmentId assignmentId,
        CourseId courseId,
        String courseName,
        String title,
        Instant deadline,
        ImportanceLevel importance,
        ProgressStatus status,
        Optional<Instant> completedAt
) { }
