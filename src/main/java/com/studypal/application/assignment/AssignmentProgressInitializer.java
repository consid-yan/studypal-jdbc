package com.studypal.application.assignment;

import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.assignment.port.AssignmentRepository;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;

import java.util.Collection;
import java.util.Comparator;

/** Inserts missing progress inside a caller-owned transaction with an exclusive Course lock. */
public final class AssignmentProgressInitializer {
    private final AssignmentRepository assignments;
    private final AssignmentProgressRepository progress;

    public AssignmentProgressInitializer(AssignmentRepository assignments, AssignmentProgressRepository progress) {
        this.assignments = assignments;
        this.progress = progress;
    }

    public void initializeForPublishedAssignment(AssignmentId assignmentId, Collection<UserId> activeRoster) {
        activeRoster.stream().distinct().sorted(Comparator.comparingLong(UserId::value))
                .forEach(studentId -> insertMissing(assignmentId, studentId));
    }

    public void initializeForEnrollment(CourseId courseId, UserId studentId) {
        assignments.findPublishedByCourseId(courseId).stream().map(Assignment::getId)
                .sorted(Comparator.comparingLong(AssignmentId::value))
                .forEach(assignmentId -> insertMissing(assignmentId, studentId));
    }

    private void insertMissing(AssignmentId assignmentId, UserId studentId) {
        if (progress.findByAssignmentIdAndStudentId(assignmentId, studentId).isEmpty()) {
            progress.insert(assignmentId, studentId);
        }
    }
}
