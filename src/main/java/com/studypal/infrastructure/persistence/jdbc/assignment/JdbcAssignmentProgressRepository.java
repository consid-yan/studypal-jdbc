package com.studypal.infrastructure.persistence.jdbc.assignment;

import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.ProgressStatus;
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

public final class JdbcAssignmentProgressRepository implements AssignmentProgressRepository {
    private static final String SELECT = """
            SELECT ap.assignment_progress_id, ap.assignment_id, ap.student_id, ap.status, ap.completed_at,
                   ap.notes, ap.blocker_reason
            FROM ASSIGNMENT_PROGRESS ap
            """;
    private static final String BY_ID = SELECT + "WHERE ap.assignment_progress_id = ?";
    private final JdbcConnectionProvider jdbc;

    public JdbcAssignmentProgressRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public AssignmentProgress insert(AssignmentId assignmentId, UserId studentId) {
        return jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareInsert("""
                    INSERT INTO ASSIGNMENT_PROGRESS (assignment_id, student_id, status)
                    VALUES (?, ?, 'NOT_STARTED')
                    """)) {
                statement.setLong(1, assignmentId.value());
                statement.setLong(2, studentId.value());
                AssignmentProgressId id = new AssignmentProgressId(JdbcWrites.insertAndGetId(statement));
                return new AssignmentProgress(id, assignmentId, studentId);
            }
        });
    }

    @Override
    public Optional<AssignmentProgress> findById(AssignmentProgressId id) {
        return jdbc.read(statements -> findById(statements, BY_ID, id));
    }

    @Override
    public Optional<AssignmentProgress> lockById(AssignmentProgressId id, LockMode mode) {
        return jdbc.lockingRead(mode, (statements, clause) -> findById(statements, BY_ID + " " + clause, id));
    }

    @Override
    public Optional<AssignmentProgress> findByAssignmentIdAndStudentId(AssignmentId assignmentId, UserId studentId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(
                    SELECT + "WHERE ap.assignment_id = ? AND ap.student_id = ?")) {
                statement.setLong(1, assignmentId.value());
                statement.setLong(2, studentId.value());
                return JdbcResults.one(statement, JdbcAssignmentProgressRepository::map);
            }
        });
    }

    @Override
    public List<AssignmentProgress> findByAssignmentId(AssignmentId assignmentId) {
        return findAll(SELECT + "WHERE ap.assignment_id = ? ORDER BY ap.student_id", assignmentId.value());
    }

    @Override
    public List<AssignmentProgress> findByStudentId(UserId studentId) {
        return findAll(SELECT + "WHERE ap.student_id = ? ORDER BY ap.assignment_id", studentId.value());
    }

    @Override
    public void update(AssignmentProgress progress) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE ASSIGNMENT_PROGRESS SET status = ?, completed_at = ?, notes = ?, blocker_reason = ?
                    WHERE assignment_progress_id = ?
                    """)) {
                long id = progress.getId().value();
                statement.setString(1, progress.getStatus().name());
                setInstant(statement, 2, progress.getCompletedAt().orElse(null));
                statement.setString(3, progress.getNotes().orElse(null));
                statement.setString(4, progress.getBlockerReason().orElse(null));
                statement.setLong(5, id);
                JdbcWrites.update(statement, statements,
                        "SELECT 1 FROM ASSIGNMENT_PROGRESS WHERE assignment_progress_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    private static Optional<AssignmentProgress> findById(
            JdbcConnectionProvider.Statements statements, String sql, AssignmentProgressId id) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement(sql)) {
            statement.setLong(1, id.value());
            return JdbcResults.one(statement, JdbcAssignmentProgressRepository::map);
        }
    }

    private List<AssignmentProgress> findAll(String sql, long value) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setLong(1, value);
                return JdbcResults.list(statement, JdbcAssignmentProgressRepository::map);
            }
        });
    }

    private static AssignmentProgress map(ResultSet row) throws SQLException {
        return new AssignmentProgress(new AssignmentProgressId(row.getLong("assignment_progress_id")),
                new AssignmentId(row.getLong("assignment_id")), new UserId(row.getLong("student_id")),
                ProgressStatus.valueOf(row.getString("status")), getInstant(row, "completed_at"),
                row.getString("notes"), row.getString("blocker_reason"));
    }
}
