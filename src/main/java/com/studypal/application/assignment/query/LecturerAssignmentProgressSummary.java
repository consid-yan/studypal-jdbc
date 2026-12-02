package com.studypal.application.assignment.query;

import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.user.account.EmailAddress;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Active learners' formal assignment statuses and any reported blockers for authorized staff. */
public record LecturerAssignmentProgressSummary(AssignmentId assignmentId, List<StudentProgress> students) {
    public LecturerAssignmentProgressSummary {
        students = List.copyOf(students);
    }

    public int activeEnrollmentCount() {
        return students.size();
    }

    public long completedCount() {
        return students.stream().filter(student -> student.status().isCompleted()).count();
    }

    public long blockedCount() {
        return students.stream().filter(student -> student.status().needsAttention()).count();
    }

    public double completionRate() {
        return students.isEmpty() ? 0.0 : (double) completedCount() / students.size();
    }

    public record StudentProgress(
            UserId studentId,
            String studentName,
            EmailAddress studentEmail,
            Optional<AssignmentProgressId> progressId,
            ProgressStatus status,
            Optional<String> blockerReason,
            Optional<Instant> completedAt,
            EnrollmentStatus enrollmentStatus
    ) {
        public boolean overdue(Instant deadline, Instant observedAt) {
            return completedAt.orElse(observedAt).isAfter(deadline);
        }
    }
}
