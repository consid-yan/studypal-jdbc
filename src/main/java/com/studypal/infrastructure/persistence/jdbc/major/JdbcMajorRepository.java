package com.studypal.infrastructure.persistence.jdbc.major;

import com.studypal.application.major.port.MajorRepository;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.model.user.student.Major;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;
import com.studypal.infrastructure.persistence.jdbc.JdbcWrites;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcMajorRepository implements MajorRepository {
    private final JdbcConnectionProvider jdbc;

    public JdbcMajorRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public Major insert(String name) {
        return jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareInsert("INSERT INTO MAJOR (name) VALUES (?)")) {
                statement.setString(1, name);
                return new Major(new MajorId(JdbcWrites.insertAndGetId(statement)), name);
            }
        });
    }

    @Override
    public Optional<Major> findById(MajorId id) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT m.major_id, m.name FROM MAJOR m WHERE m.major_id = ?
                    """)) {
                statement.setLong(1, id.value());
                return JdbcResults.one(statement, JdbcMajorRepository::map);
            }
        });
    }

    @Override
    public List<Major> findAll() {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT m.major_id, m.name FROM MAJOR m ORDER BY m.major_id
                    """)) {
                return JdbcResults.list(statement, JdbcMajorRepository::map);
            }
        });
    }

    @Override
    public void update(Major major) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("UPDATE MAJOR SET name = ? WHERE major_id = ?")) {
                long id = major.id().value();
                statement.setString(1, major.name());
                statement.setLong(2, id);
                JdbcWrites.update(statement, statements, "SELECT 1 FROM MAJOR WHERE major_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    @Override
    public boolean existsByStudentReference(MajorId id) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT 1 FROM STUDENT s WHERE s.major_id = ? LIMIT 1
                    """)) {
                statement.setLong(1, id.value());
                return JdbcResults.exists(statement);
            }
        });
    }

    @Override
    public boolean deleteById(MajorId id) {
        return jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("DELETE FROM MAJOR WHERE major_id = ?")) {
                statement.setLong(1, id.value());
                return JdbcWrites.deleteUnreferenced(statement);
            }
        });
    }

    private static Major map(ResultSet row) throws SQLException {
        return new Major(new MajorId(row.getLong("major_id")), row.getString("name"));
    }
}
