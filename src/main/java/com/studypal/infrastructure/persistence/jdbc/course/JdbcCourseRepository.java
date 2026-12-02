package com.studypal.infrastructure.persistence.jdbc.course;

import com.studypal.application.course.port.CourseRepository;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.AcademicYear;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.InvitationCode;
import com.studypal.domain.model.course.Semester;
import com.studypal.domain.model.course.Term;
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

public final class JdbcCourseRepository implements CourseRepository {
    private static final String SELECT = """
            SELECT c.course_id, c.course_code, c.lecturer_id, c.course_name, c.academic_year_start,
                   c.term, c.description, c.status, c.invitation_code, c.invitation_expires_at,
                   c.created_at, c.archived_at
            FROM COURSE c
            """;
    private static final String BY_ID = SELECT + "WHERE c.course_id = ?";
    private final JdbcConnectionProvider jdbc;

    public JdbcCourseRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public Course insert(CourseCode code, UserId lecturerId, String name, Semester semester,
                         String description, Instant createdAt) {
        return jdbc.write(statements -> {
            Instant storedCreatedAt = toMicros(Objects.requireNonNull(createdAt, "createdAt"));
            try (PreparedStatement statement = statements.prepareInsert("""
                    INSERT INTO COURSE (course_code, lecturer_id, course_name, academic_year_start, term,
                                        description, status, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?)
                    """)) {
                statement.setString(1, code.value());
                statement.setLong(2, lecturerId.value());
                statement.setString(3, name);
                statement.setInt(4, semester.academicYear().startYear());
                statement.setString(5, semester.term().name());
                statement.setString(6, description);
                setInstant(statement, 7, storedCreatedAt);
                CourseId id = new CourseId(JdbcWrites.insertAndGetId(statement));
                return new Course(id, code, lecturerId, name, semester, description, storedCreatedAt);
            }
        });
    }

    @Override
    public Optional<Course> findById(CourseId id) {
        return jdbc.read(statements -> findById(statements, BY_ID, id));
    }

    @Override
    public Optional<Course> lockById(CourseId id, LockMode mode) {
        return jdbc.lockingRead(mode, (statements, clause) -> findById(statements, BY_ID + " " + clause, id));
    }

    @Override
    public List<Course> findByCode(CourseCode code) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(
                    SELECT + "WHERE c.course_code = ? ORDER BY c.course_id")) {
                statement.setString(1, code.value());
                return JdbcResults.list(statement, JdbcCourseRepository::map);
            }
        });
    }

    @Override
    public List<Course> findByLecturerId(UserId lecturerId) {
        return findByLecturer(SELECT + "WHERE c.lecturer_id = ? ORDER BY c.course_id", lecturerId);
    }

    @Override
    public List<Course> findActiveByLecturerId(UserId lecturerId) {
        return findByLecturer(SELECT + "WHERE c.lecturer_id = ? AND c.status = 'ACTIVE' ORDER BY c.course_id",
                lecturerId);
    }

    @Override
    public Optional<CourseId> findByInvitationCode(InvitationCode code) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT c.course_id FROM COURSE c WHERE c.invitation_code = ?
                    """)) {
                statement.setString(1, code.value());
                return JdbcResults.one(statement, row -> new CourseId(row.getLong("course_id")));
            }
        });
    }

    @Override
    public boolean existsByInvitationCode(InvitationCode code) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(
                    "SELECT 1 FROM COURSE c WHERE c.invitation_code = ?")) {
                statement.setString(1, code.value());
                return JdbcResults.exists(statement);
            }
        });
    }

    @Override
    public void update(Course course) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE COURSE SET lecturer_id = ?, course_name = ?, academic_year_start = ?, term = ?,
                        description = ?, status = ?, invitation_code = ?, invitation_expires_at = ?, archived_at = ?
                    WHERE course_id = ?
                    """)) {
                long id = course.getId().value();
                statement.setLong(1, course.getLecturerId().value());
                statement.setString(2, course.getName());
                statement.setInt(3, course.getSemester().academicYear().startYear());
                statement.setString(4, course.getSemester().term().name());
                statement.setString(5, course.getDescription().orElse(null));
                statement.setString(6, course.getStatus().name());
                statement.setString(7, course.getInvitationCode().map(InvitationCode::value).orElse(null));
                setInstant(statement, 8, course.getInvitationExpiresAt().orElse(null));
                setInstant(statement, 9, course.getArchivedAt().orElse(null));
                statement.setLong(10, id);
                JdbcWrites.update(statement, statements, "SELECT 1 FROM COURSE WHERE course_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    private static Optional<Course> findById(JdbcConnectionProvider.Statements statements, String sql, CourseId id)
            throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement(sql)) {
            statement.setLong(1, id.value());
            return JdbcResults.one(statement, JdbcCourseRepository::map);
        }
    }

    private List<Course> findByLecturer(String sql, UserId lecturerId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setLong(1, lecturerId.value());
                return JdbcResults.list(statement, JdbcCourseRepository::map);
            }
        });
    }

    private static Course map(ResultSet row) throws SQLException {
        String invitation = row.getString("invitation_code");
        return new Course(new CourseId(row.getLong("course_id")), new CourseCode(row.getString("course_code")),
                new UserId(row.getLong("lecturer_id")), row.getString("course_name"),
                new Semester(new AcademicYear(row.getInt("academic_year_start")), Term.valueOf(row.getString("term"))),
                row.getString("description"), CourseStatus.valueOf(row.getString("status")),
                invitation == null ? null : new InvitationCode(invitation), getInstant(row, "invitation_expires_at"),
                getInstant(row, "created_at"), getInstant(row, "archived_at"));
    }
}
