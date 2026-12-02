package com.studypal.infrastructure.persistence.jdbc.account;

import com.studypal.application.account.port.LecturerRepository;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.lecturer.AcademicTitle;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.domain.model.user.lecturer.Lecturer;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;
import com.studypal.infrastructure.persistence.jdbc.JdbcWrites;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;

public final class JdbcLecturerRepository implements LecturerRepository {
    private static final String SELECT = """
            SELECT l.lecturer_id, l.employee_no, l.department, l.title, l.office
            FROM LECTURER l
            """;
    private final JdbcConnectionProvider jdbc;

    public JdbcLecturerRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public void insert(Lecturer lecturer) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    INSERT INTO LECTURER (lecturer_id, employee_no, department, title, office)
                    VALUES (?, ?, ?, ?, ?)
                    """)) {
                statement.setLong(1, lecturer.id().value());
                statement.setLong(2, lecturer.employeeNo().value());
                statement.setString(3, lecturer.department().name());
                statement.setString(4, lecturer.title() == null ? null : lecturer.title().name());
                statement.setString(5, lecturer.office());
                JdbcWrites.insert(statement);
            }
            return null;
        });
    }

    @Override
    public Optional<Lecturer> findById(UserId id) {
        return find(SELECT + "WHERE l.lecturer_id = ?", id.value());
    }

    @Override
    public Optional<Lecturer> findByEmployeeNumber(EmployeeNumber number) {
        return find(SELECT + "WHERE l.employee_no = ?", number.value());
    }

    @Override
    public void update(Lecturer lecturer) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE LECTURER SET department = ?, title = ?, office = ?
                    WHERE lecturer_id = ?
                    """)) {
                long id = lecturer.id().value();
                statement.setString(1, lecturer.department().name());
                statement.setString(2, lecturer.title() == null ? null : lecturer.title().name());
                statement.setString(3, lecturer.office());
                statement.setLong(4, id);
                JdbcWrites.update(statement, statements, "SELECT 1 FROM LECTURER WHERE lecturer_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    private Optional<Lecturer> find(String sql, long value) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setLong(1, value);
                return JdbcResults.one(statement, JdbcLecturerRepository::map);
            }
        });
    }

    private static Lecturer map(ResultSet row) throws SQLException {
        String title = row.getString("title");
        return new Lecturer(new UserId(row.getLong("lecturer_id")), new EmployeeNumber(row.getLong("employee_no")),
                new Department(row.getString("department")), title == null ? null : AcademicTitle.valueOf(title),
                row.getString("office"));
    }
}
