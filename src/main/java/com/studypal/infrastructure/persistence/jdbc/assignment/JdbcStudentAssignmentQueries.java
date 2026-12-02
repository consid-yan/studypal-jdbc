package com.studypal.infrastructure.persistence.jdbc.assignment;

import com.studypal.application.assignment.query.StudentAssignmentQueries;
import com.studypal.application.assignment.query.StudentAssignmentSummary;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.getInstant;

public final class JdbcStudentAssignmentQueries implements StudentAssignmentQueries {
    private final JdbcConnectionProvider jdbc;

    public JdbcStudentAssignmentQueries(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public List<LearningRecord> findLearningRecords(UserId studentId) {
        return jdbc.read(statements -> {
            try (var statement = statements.prepareStatement("""
                    SELECT a.assignment_id, a.course_id, c.course_name, a.title, a.deadline, a.importance,
                           ap.status AS progress_status, ap.completed_at, ap.assignment_progress_id,
                           a.status AS assignment_status, c.status AS course_status, e.status AS enrollment_status
                    FROM ASSIGNMENT_PROGRESS ap
                    JOIN ASSIGNMENT a ON a.assignment_id = ap.assignment_id AND a.status IN ('PUBLISHED', 'CANCELLED')
                    JOIN COURSE c ON c.course_id = a.course_id
                    LEFT JOIN ENROLLMENT e ON e.course_id = c.course_id AND e.student_id = ap.student_id
                    WHERE ap.student_id = ?
                    ORDER BY a.deadline, a.assignment_id
                    """)) {
                statement.setLong(1, studentId.value());
                return JdbcResults.list(statement, row -> {
                    String enrollment = row.getString("enrollment_status");
                    return new LearningRecord(map(row), new AssignmentProgressId(row.getLong("assignment_progress_id")),
                            AssignmentStatus.valueOf(row.getString("assignment_status")),
                            CourseStatus.valueOf(row.getString("course_status")),
                            enrollment == null ? null : EnrollmentStatus.valueOf(enrollment));
                });
            }
        });
    }

    @Override
    public List<StudentAssignmentSummary> findByStudentId(UserId studentId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT a.assignment_id, a.course_id, c.course_name, a.title, a.deadline, a.importance,
                           COALESCE(ap.status, 'NOT_STARTED') AS progress_status, ap.completed_at
                    FROM ENROLLMENT e
                    JOIN COURSE c ON c.course_id = e.course_id
                    JOIN ASSIGNMENT a ON a.course_id = c.course_id AND a.status = 'PUBLISHED'
                    LEFT JOIN ASSIGNMENT_PROGRESS ap ON ap.assignment_id = a.assignment_id
                        AND ap.student_id = e.student_id
                    WHERE e.student_id = ? AND e.status = 'ACTIVE'
                    ORDER BY a.deadline, a.assignment_id
                    """)) {
                statement.setLong(1, studentId.value());
                return JdbcResults.list(statement, JdbcStudentAssignmentQueries::map);
            }
        });
    }

    private static StudentAssignmentSummary map(ResultSet row) throws SQLException {
        return new StudentAssignmentSummary(new AssignmentId(row.getLong("assignment_id")),
                new CourseId(row.getLong("course_id")), row.getString("course_name"), row.getString("title"),
                Objects.requireNonNull(getInstant(row, "deadline"), "deadline"),
                ImportanceLevel.valueOf(row.getString("importance")), ProgressStatus.valueOf(row.getString("progress_status")),
                Optional.ofNullable(getInstant(row, "completed_at")));
    }
}
