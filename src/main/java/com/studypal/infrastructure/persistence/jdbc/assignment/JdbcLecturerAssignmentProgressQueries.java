package com.studypal.infrastructure.persistence.jdbc.assignment;

import com.studypal.application.assignment.query.LecturerAssignmentProgressQueries;
import com.studypal.application.assignment.query.LecturerAssignmentProgressSummary;
import com.studypal.application.assignment.query.LecturerAssignmentProgressSummary.StudentProgress;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.getInstant;

public final class JdbcLecturerAssignmentProgressQueries implements LecturerAssignmentProgressQueries {
    private static final String ROSTER = """
            SELECT e.student_id, ua.full_name AS student_name, ua.email AS student_email,
                   ap.assignment_progress_id, COALESCE(ap.status, 'NOT_STARTED') AS progress_status,
                   ap.blocker_reason, ap.completed_at, e.status AS enrollment_status
            FROM ASSIGNMENT a
            LEFT JOIN ENROLLMENT e ON e.course_id = a.course_id%s
            LEFT JOIN USER_ACCOUNT ua ON ua.user_id = e.student_id
            LEFT JOIN ASSIGNMENT_PROGRESS ap ON ap.assignment_id = a.assignment_id
                AND ap.student_id = e.student_id
            WHERE a.assignment_id = ? AND %s
            ORDER BY e.student_id
            """;
    private final JdbcConnectionProvider jdbc;

    public JdbcLecturerAssignmentProgressQueries(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public Optional<LecturerAssignmentProgressSummary> findByAssignmentId(AssignmentId assignmentId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(
                    ROSTER.formatted(" AND e.status = 'ACTIVE'", "a.status = 'PUBLISHED'"))) {
                statement.setLong(1, assignmentId.value());
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        return Optional.empty();
                    }
                    List<StudentProgress> students = new ArrayList<>();
                    do {
                        long studentId = rows.getLong("student_id");
                        if (!rows.wasNull()) {
                            students.add(JdbcResults.mapRow(rows, row -> mapStudent(row, studentId)));
                        }
                    } while (rows.next());
                    return Optional.of(new LecturerAssignmentProgressSummary(assignmentId, students));
                }
            }
        });
    }

    @Override
    public List<StudentProgress> findHistory(AssignmentId assignmentId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(ROSTER.formatted("", """
                    ap.assignment_progress_id IS NOT NULL AND (a.status = 'CANCELLED'
                        OR (a.status = 'PUBLISHED' AND e.status <> 'ACTIVE'))
                    """))) {
                statement.setLong(1, assignmentId.value());
                return JdbcResults.list(statement, row -> mapStudent(row, row.getLong("student_id")));
            }
        });
    }

    private static StudentProgress mapStudent(ResultSet row, long studentId) throws SQLException {
        long progressKey = row.getLong("assignment_progress_id");
        Optional<AssignmentProgressId> progressId = row.wasNull()
                ? Optional.empty() : Optional.of(new AssignmentProgressId(progressKey));
        return new StudentProgress(new UserId(studentId), Objects.requireNonNull(row.getString("student_name")),
                new EmailAddress(row.getString("student_email")), progressId,
                ProgressStatus.valueOf(row.getString("progress_status")),
                Optional.ofNullable(row.getString("blocker_reason")),
                Optional.ofNullable(getInstant(row, "completed_at")),
                EnrollmentStatus.valueOf(row.getString("enrollment_status")));
    }
}
