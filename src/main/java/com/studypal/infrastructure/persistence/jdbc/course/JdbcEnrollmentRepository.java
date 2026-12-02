package com.studypal.infrastructure.persistence.jdbc.course;

import com.studypal.application.course.port.EnrollmentRepository;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;
import com.studypal.infrastructure.persistence.jdbc.JdbcWrites;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.getInstant;
import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.setInstant;
import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.toMicros;

public final class JdbcEnrollmentRepository implements EnrollmentRepository {
    private static final String SELECT = """
            SELECT e.enrollment_id, e.course_id, e.student_id, e.status, e.enrolled_at, e.deactivated_at
            FROM ENROLLMENT e
            """;
    private static final String BY_PAIR = "WHERE e.course_id = ? AND e.student_id = ?";
    private final JdbcConnectionProvider jdbc;

    public JdbcEnrollmentRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public Enrollment insert(CourseId courseId, UserId studentId, Instant enrolledAt) {
        return jdbc.write(statements -> {
            Instant storedEnrolledAt = toMicros(enrolledAt);
            try (PreparedStatement statement = statements.prepareInsert("""
                    INSERT INTO ENROLLMENT (course_id, student_id, status, enrolled_at)
                    VALUES (?, ?, 'ACTIVE', ?)
                    """)) {
                statement.setLong(1, courseId.value());
                statement.setLong(2, studentId.value());
                setInstant(statement, 3, storedEnrolledAt);
                EnrollmentId id = new EnrollmentId(JdbcWrites.insertAndGetId(statement));
                return new Enrollment(id, courseId, studentId, storedEnrolledAt);
            }
        });
    }

    @Override
    public Optional<Enrollment> findById(EnrollmentId id) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(SELECT + "WHERE e.enrollment_id = ?")) {
                statement.setLong(1, id.value());
                return JdbcResults.one(statement, JdbcEnrollmentRepository::map);
            }
        });
    }

    @Override
    public Optional<Enrollment> findByCourseIdAndStudentId(CourseId courseId, UserId studentId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(SELECT + BY_PAIR)) {
                statement.setLong(1, courseId.value());
                statement.setLong(2, studentId.value());
                return JdbcResults.one(statement, JdbcEnrollmentRepository::map);
            }
        });
    }

    @Override
    public List<Enrollment> findActiveByCourseId(CourseId courseId) {
        return findAll(SELECT + "WHERE e.course_id = ? AND e.status = 'ACTIVE' ORDER BY e.student_id",
                courseId.value());
    }

    @Override
    public List<Enrollment> findByStudentId(UserId studentId) {
        return findAll(SELECT + "WHERE e.student_id = ? ORDER BY e.course_id", studentId.value());
    }

    @Override
    public boolean existsActiveByCourseIdAndStudentId(CourseId courseId, UserId studentId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(
                    "SELECT 1 FROM ENROLLMENT e " + BY_PAIR + " AND e.status = 'ACTIVE'")) {
                statement.setLong(1, courseId.value());
                statement.setLong(2, studentId.value());
                return JdbcResults.exists(statement);
            }
        });
    }

    @Override
    public void update(Enrollment enrollment) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE ENROLLMENT SET status = ?, deactivated_at = ? WHERE enrollment_id = ?
                    """)) {
                long id = enrollment.id().value();
                statement.setString(1, enrollment.status().name());
                setInstant(statement, 2, enrollment.deactivatedAt().orElse(null));
                statement.setLong(3, id);
                JdbcWrites.update(statement, statements,
                        "SELECT 1 FROM ENROLLMENT WHERE enrollment_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    private List<Enrollment> findAll(String sql, long value) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setLong(1, value);
                return JdbcResults.list(statement, JdbcEnrollmentRepository::map);
            }
        });
    }

    private static Enrollment map(ResultSet row) throws SQLException {
        return new Enrollment(new EnrollmentId(row.getLong("enrollment_id")), new CourseId(row.getLong("course_id")),
                new UserId(row.getLong("student_id")), EnrollmentStatus.valueOf(row.getString("status")),
                getInstant(row, "enrolled_at"), getInstant(row, "deactivated_at"));
    }
}
