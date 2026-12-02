package com.studypal.infrastructure.persistence.jdbc.assignment;

import com.studypal.application.assignment.port.AssignmentRepository;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ImportanceLevel;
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

public final class JdbcAssignmentRepository implements AssignmentRepository {
    private static final String SELECT = """
            SELECT a.assignment_id, a.course_id, a.creator_id, a.title, a.description, a.deadline,
                   a.importance, a.status, a.created_at
            FROM ASSIGNMENT a
            """;
    private static final String BY_ID = SELECT + "WHERE a.assignment_id = ?";
    private final JdbcConnectionProvider jdbc;

    public JdbcAssignmentRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public Assignment insert(CourseId courseId, UserId creatorId, String title, String description,
                             Instant deadline, ImportanceLevel importance, Instant createdAt) {
        return jdbc.write(statements -> {
            Instant storedDeadline = toMicros(Objects.requireNonNull(deadline, "deadline"));
            Instant storedCreatedAt = toMicros(Objects.requireNonNull(createdAt, "createdAt"));
            try (PreparedStatement statement = statements.prepareInsert("""
                    INSERT INTO ASSIGNMENT (course_id, creator_id, title, description, deadline, importance,
                                            status, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, 'DRAFT', ?)
                    """)) {
                statement.setLong(1, courseId.value());
                statement.setLong(2, creatorId.value());
                statement.setString(3, title);
                statement.setString(4, description);
                setInstant(statement, 5, storedDeadline);
                statement.setString(6, importance.name());
                setInstant(statement, 7, storedCreatedAt);
                AssignmentId id = new AssignmentId(JdbcWrites.insertAndGetId(statement));
                return new Assignment(id, courseId, creatorId, title, description, storedDeadline, importance, storedCreatedAt);
            }
        });
    }

    @Override
    public Optional<Assignment> findById(AssignmentId id) {
        return jdbc.read(statements -> findById(statements, BY_ID, id));
    }

    @Override
    public Optional<Assignment> lockById(AssignmentId id, LockMode mode) {
        return jdbc.lockingRead(mode, (statements, clause) -> findById(statements, BY_ID + " " + clause, id));
    }

    @Override
    public List<Assignment> findByCourseId(CourseId courseId) {
        return findAll(SELECT + "WHERE a.course_id = ? ORDER BY a.assignment_id", courseId.value());
    }

    @Override
    public List<Assignment> findPublishedByCourseId(CourseId courseId) {
        return findAll(SELECT + "WHERE a.course_id = ? AND a.status = 'PUBLISHED' ORDER BY a.assignment_id", courseId.value());
    }

    @Override
    public List<Assignment> findByCreatorId(UserId creatorId) {
        return findAll(SELECT + "WHERE a.creator_id = ? ORDER BY a.assignment_id", creatorId.value());
    }

    @Override
    public void update(Assignment assignment) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE ASSIGNMENT SET title = ?, description = ?, deadline = ?, importance = ?, status = ?
                    WHERE assignment_id = ?
                    """)) {
                long id = assignment.getId().value();
                statement.setString(1, assignment.getTitle());
                statement.setString(2, assignment.getDescription().orElse(null));
                setInstant(statement, 3, assignment.getDeadline());
                statement.setString(4, assignment.getImportance().name());
                statement.setString(5, assignment.getStatus().name());
                statement.setLong(6, id);
                JdbcWrites.update(statement, statements,
                        "SELECT 1 FROM ASSIGNMENT WHERE assignment_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    @Override
    public boolean deleteDraft(AssignmentId id) {
        return jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    DELETE FROM ASSIGNMENT WHERE assignment_id = ? AND status = 'DRAFT'
                    """)) {
                statement.setLong(1, id.value());
                return JdbcWrites.deleteUnreferenced(statement);
            }
        });
    }

    private static Optional<Assignment> findById(
            JdbcConnectionProvider.Statements statements, String sql, AssignmentId id) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement(sql)) {
            statement.setLong(1, id.value());
            return JdbcResults.one(statement, JdbcAssignmentRepository::map);
        }
    }

    private List<Assignment> findAll(String sql, long value) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setLong(1, value);
                return JdbcResults.list(statement, JdbcAssignmentRepository::map);
            }
        });
    }

    private static Assignment map(ResultSet row) throws SQLException {
        return new Assignment(new AssignmentId(row.getLong("assignment_id")), new CourseId(row.getLong("course_id")),
                new UserId(row.getLong("creator_id")), row.getString("title"), row.getString("description"),
                getInstant(row, "deadline"), ImportanceLevel.valueOf(row.getString("importance")),
                AssignmentStatus.valueOf(row.getString("status")), getInstant(row, "created_at"));
    }
}
