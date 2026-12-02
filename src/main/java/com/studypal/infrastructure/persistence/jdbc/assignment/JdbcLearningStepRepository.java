package com.studypal.infrastructure.persistence.jdbc.assignment;

import com.studypal.application.assignment.port.LearningStepRepository;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.LearningStepId;
import com.studypal.domain.model.assignment.LearningStep;
import com.studypal.domain.model.assignment.ProgressStatus;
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

public final class JdbcLearningStepRepository implements LearningStepRepository {
    private static final String SELECT = """
            SELECT ls.learning_step_id, ls.assignment_progress_id, ls.title, ls.description, ls.planned_start,
                   ls.planned_end, ls.status, ls.completed_at, ls.notes
            FROM LEARNING_STEP ls
            """;
    private static final String BY_ID = SELECT + "WHERE ls.learning_step_id = ?";
    private final JdbcConnectionProvider jdbc;

    public JdbcLearningStepRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public LearningStep insert(AssignmentProgressId progressId, String title, String description,
                               Instant plannedStart, Instant plannedEnd) {
        return jdbc.write(statements -> {
            Instant storedStart = toMicros(plannedStart);
            Instant storedEnd = toMicros(plannedEnd);
            validateStoredPlan(storedStart, storedEnd);
            try (PreparedStatement statement = statements.prepareInsert("""
                    INSERT INTO LEARNING_STEP (assignment_progress_id, title, description, planned_start,
                                               planned_end, status)
                    VALUES (?, ?, ?, ?, ?, 'NOT_STARTED')
                    """)) {
                statement.setLong(1, progressId.value());
                statement.setString(2, title);
                statement.setString(3, description);
                setInstant(statement, 4, storedStart);
                setInstant(statement, 5, storedEnd);
                LearningStepId id = new LearningStepId(JdbcWrites.insertAndGetId(statement));
                return new LearningStep(id, progressId, title, description, storedStart, storedEnd);
            }
        });
    }

    @Override
    public Optional<LearningStep> findById(LearningStepId id) {
        return jdbc.read(statements -> findById(statements, BY_ID, id));
    }

    @Override
    public Optional<LearningStep> lockById(LearningStepId id, LockMode mode) {
        return jdbc.lockingRead(mode, (statements, clause) -> findById(statements, BY_ID + " " + clause, id));
    }

    @Override
    public List<LearningStep> findByAssignmentProgressId(AssignmentProgressId progressId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(
                    SELECT + "WHERE ls.assignment_progress_id = ? ORDER BY ls.learning_step_id")) {
                statement.setLong(1, progressId.value());
                return JdbcResults.list(statement, JdbcLearningStepRepository::map);
            }
        });
    }

    @Override
    public void update(LearningStep step) {
        jdbc.write(statements -> {
            Instant storedStart = toMicros(step.getPlannedStart().orElse(null));
            Instant storedEnd = toMicros(step.getPlannedEnd().orElse(null));
            validateStoredPlan(storedStart, storedEnd);
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE LEARNING_STEP SET title = ?, description = ?, planned_start = ?, planned_end = ?,
                        status = ?, completed_at = ?, notes = ?
                    WHERE learning_step_id = ?
                    """)) {
                long id = step.getId().value();
                statement.setString(1, step.getTitle());
                statement.setString(2, step.getDescription().orElse(null));
                setInstant(statement, 3, storedStart);
                setInstant(statement, 4, storedEnd);
                statement.setString(5, step.getStatus().name());
                setInstant(statement, 6, step.getCompletedAt().orElse(null));
                statement.setString(7, step.getNotes().orElse(null));
                statement.setLong(8, id);
                JdbcWrites.update(statement, statements,
                        "SELECT 1 FROM LEARNING_STEP WHERE learning_step_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    @Override
    public boolean deleteById(LearningStepId id) {
        return jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    DELETE FROM LEARNING_STEP WHERE learning_step_id = ?
                    """)) {
                statement.setLong(1, id.value());
                return statement.executeUpdate() != 0;
            }
        });
    }

    private static Optional<LearningStep> findById(
            JdbcConnectionProvider.Statements statements, String sql, LearningStepId id) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement(sql)) {
            statement.setLong(1, id.value());
            return JdbcResults.one(statement, JdbcLearningStepRepository::map);
        }
    }

    private static void validateStoredPlan(Instant start, Instant end) {
        if (start != null && end != null && !end.isAfter(start)) {
            throw new DomainException(DomainErrorCode.INVALID_TIME_RANGE,
                    "Planned end must be later than planned start at database precision");
        }
    }

    private static LearningStep map(ResultSet row) throws SQLException {
        return new LearningStep(new LearningStepId(row.getLong("learning_step_id")),
                new AssignmentProgressId(row.getLong("assignment_progress_id")), row.getString("title"),
                row.getString("description"), getInstant(row, "planned_start"), getInstant(row, "planned_end"),
                ProgressStatus.valueOf(row.getString("status")), getInstant(row, "completed_at"),
                row.getString("notes"));
    }
}
