package com.studypal.application.course.query;

import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.user.account.AccountStatus;

import java.time.Instant;
import java.util.List;
import java.util.function.ToLongFunction;

public final class CourseWorkspace {
    public static final int PAGE_SIZE = 50;

    private CourseWorkspace() { }

    public enum Participation { ENROLLED, ASSISTANT, HISTORY }
    public enum RosterGroup { ENROLLMENTS, ASSISTANTS }

    public record Page<T>(List<T> entries, Long nextAfter) {
        public Page {
            entries = List.copyOf(entries);
        }

        public static <T> Page<T> from(List<T> rows, ToLongFunction<T> id) {
            var entries = rows.subList(0, Math.min(rows.size(), PAGE_SIZE));
            return new Page<>(entries, rows.size() > PAGE_SIZE ? id.applyAsLong(entries.getLast()) : null);
        }
    }

    public record Entry(CourseSummary course, EnrollmentStatus enrollment, boolean assistant,
                        long published, long possible, long completed) {
        public int percent() {
            return possible == 0 ? 0 : (int) (100.0 * completed / possible);
        }
    }

    public record StudentTotals(long enrolled, long assistant, long published, long completed) {
        public int percent() {
            return published == 0 ? 0 : (int) (100.0 * completed / published);
        }
    }

    public record Member(UserId id, String fullName, AccountStatus accountStatus, EnrollmentId enrollmentId,
                         EnrollmentStatus enrollmentStatus, Instant since, Instant endedAt) { }

    public record Candidate(UserId id, String fullName) { }
}
