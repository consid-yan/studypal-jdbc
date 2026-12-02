package com.studypal.infrastructure.persistence.jdbc.assignment;

import com.studypal.application.assignment.port.AssignmentFeedbackRepository;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.AssignmentFeedbackId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.AssignmentFeedback;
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

public final class JdbcAssignmentFeedbackRepository implements AssignmentFeedbackRepository {
    private static final String SELECT = """
            SELECT af.assignment_feedback_id, af.assignment_progress_id, af.author_id, af.content,
                   af.created_at, af.updated_at
            FROM ASSIGNMENT_FEEDBACK af
            """;
    private static final String BY_ID = SELECT + "WHERE af.assignment_feedback_id = ?";
    private final JdbcConnectionProvider jdbc;

    public JdbcAssignmentFeedbackRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public AssignmentFeedback insert(AssignmentProgressId progressId, UserId authorId, String content, Instant createdAt) {
        return jdbc.write(statements -> {
            Instant storedCreatedAt = toMicros(Objects.requireNonNull(createdAt, "createdAt"));
            try (PreparedStatement statement = statements.prepareInsert("""
                    INSERT INTO ASSIGNMENT_FEEDBACK (assignment_progress_id, author_id, content, created_at)
                    VALUES (?, ?, ?, ?)
                    """)) {
                statement.setLong(1, progressId.value());
                statement.setLong(2, authorId.value());
                statement.setString(3, content);
                setInstant(statement, 4, storedCreatedAt);
                AssignmentFeedbackId id = new AssignmentFeedbackId(JdbcWrites.insertAndGetId(statement));
                return new AssignmentFeedback(id, progressId, authorId, content, storedCreatedAt);
            }
        });
    }

    @Override
    public Optional<AssignmentFeedback> findById(AssignmentFeedbackId id) {
        return jdbc.read(statements -> findById(statements, BY_ID, id));
    }

    @Override
    public Optional<AssignmentFeedback> lockById(AssignmentFeedbackId id, LockMode mode) {
        return jdbc.lockingRead(mode, (statements, clause) -> findById(statements, BY_ID + " " + clause, id));
    }

    @Override
    public List<AssignmentFeedback> findByAssignmentProgressId(AssignmentProgressId progressId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(
                    SELECT + "WHERE af.assignment_progress_id = ? ORDER BY af.created_at, af.assignment_feedback_id")) {
                statement.setLong(1, progressId.value());
                return JdbcResults.list(statement, JdbcAssignmentFeedbackRepository::map);
            }
        });
    }

    @Override
    public void update(AssignmentFeedback feedback) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE ASSIGNMENT_FEEDBACK SET content = ?, updated_at = ? WHERE assignment_feedback_id = ?
                    """)) {
                long id = feedback.getId().value();
                statement.setString(1, feedback.getContent());
                setInstant(statement, 2, feedback.getUpdatedAt().orElse(null));
                statement.setLong(3, id);
                JdbcWrites.update(statement, statements,
                        "SELECT 1 FROM ASSIGNMENT_FEEDBACK WHERE assignment_feedback_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    @Override
    public boolean deleteById(AssignmentFeedbackId id) {
        return jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    DELETE FROM ASSIGNMENT_FEEDBACK WHERE assignment_feedback_id = ?
                    """)) {
                statement.setLong(1, id.value());
                return statement.executeUpdate() != 0;
            }
        });
    }

    private static Optional<AssignmentFeedback> findById(
            JdbcConnectionProvider.Statements statements, String sql, AssignmentFeedbackId id) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement(sql)) {
            statement.setLong(1, id.value());
            return JdbcResults.one(statement, JdbcAssignmentFeedbackRepository::map);
        }
    }

    private static AssignmentFeedback map(ResultSet row) throws SQLException {
        return new AssignmentFeedback(new AssignmentFeedbackId(row.getLong("assignment_feedback_id")),
                new AssignmentProgressId(row.getLong("assignment_progress_id")), new UserId(row.getLong("author_id")),
                row.getString("content"), getInstant(row, "created_at"), getInstant(row, "updated_at"));
    }
}
