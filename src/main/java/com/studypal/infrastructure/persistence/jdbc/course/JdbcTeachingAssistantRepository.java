package com.studypal.infrastructure.persistence.jdbc.course;

import com.studypal.application.course.port.TeachingAssistantRepository;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.TeachingAssistantAssignment;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;
import com.studypal.infrastructure.persistence.jdbc.JdbcWrites;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.getInstant;
import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.setInstant;

public final class JdbcTeachingAssistantRepository implements TeachingAssistantRepository {
    private static final String SELECT = """
            SELECT ta.course_id, ta.assistant_id, ta.assigned_at
            FROM TEACHING_ASSISTANT_ASSIGNMENT ta
            """;
    private static final String BY_PAIR = "WHERE ta.course_id = ? AND ta.assistant_id = ?";
    private final JdbcConnectionProvider jdbc;

    public JdbcTeachingAssistantRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public void insert(TeachingAssistantAssignment assignment) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    INSERT INTO TEACHING_ASSISTANT_ASSIGNMENT (course_id, assistant_id, assigned_at)
                    VALUES (?, ?, ?)
                    """)) {
                bindPair(statement, assignment.courseId(), assignment.assistantId());
                setInstant(statement, 3, assignment.assignedAt());
                JdbcWrites.insert(statement);
            }
            return null;
        });
    }

    @Override
    public Optional<TeachingAssistantAssignment> findByCourseIdAndAssistantId(CourseId courseId, UserId assistantId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(SELECT + BY_PAIR)) {
                bindPair(statement, courseId, assistantId);
                return JdbcResults.one(statement, JdbcTeachingAssistantRepository::map);
            }
        });
    }

    @Override
    public boolean existsByCourseIdAndAssistantId(CourseId courseId, UserId assistantId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(
                    "SELECT 1 FROM TEACHING_ASSISTANT_ASSIGNMENT ta " + BY_PAIR)) {
                bindPair(statement, courseId, assistantId);
                return JdbcResults.exists(statement);
            }
        });
    }

    @Override
    public List<TeachingAssistantAssignment> findByCourseId(CourseId courseId) {
        return findAll(SELECT + "WHERE ta.course_id = ? ORDER BY ta.assistant_id", courseId.value());
    }

    @Override
    public List<TeachingAssistantAssignment> findByAssistantId(UserId assistantId) {
        return findAll(SELECT + "WHERE ta.assistant_id = ? ORDER BY ta.course_id", assistantId.value());
    }

    @Override
    public boolean deleteById(CourseId courseId, UserId assistantId) {
        return jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    DELETE FROM TEACHING_ASSISTANT_ASSIGNMENT WHERE course_id = ? AND assistant_id = ?
                    """)) {
                bindPair(statement, courseId, assistantId);
                return statement.executeUpdate() != 0;
            }
        });
    }

    private List<TeachingAssistantAssignment> findAll(String sql, long value) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setLong(1, value);
                return JdbcResults.list(statement, JdbcTeachingAssistantRepository::map);
            }
        });
    }

    private static void bindPair(PreparedStatement statement, CourseId courseId, UserId assistantId)
            throws SQLException {
        statement.setLong(1, courseId.value());
        statement.setLong(2, assistantId.value());
    }

    private static TeachingAssistantAssignment map(ResultSet row) throws SQLException {
        return new TeachingAssistantAssignment(new CourseId(row.getLong("course_id")),
                new UserId(row.getLong("assistant_id")), getInstant(row, "assigned_at"));
    }
}
