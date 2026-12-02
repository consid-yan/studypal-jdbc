package com.studypal.infrastructure.persistence.jdbc.account;

import com.studypal.application.account.port.StudentRepository;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.student.DegreeLevel;
import com.studypal.domain.model.user.student.Student;
import com.studypal.domain.model.user.student.StudentNumber;
import com.studypal.domain.model.user.student.YearOfStudy;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;
import com.studypal.infrastructure.persistence.jdbc.JdbcWrites;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;

public final class JdbcStudentRepository implements StudentRepository {
    private static final int MISSING_FOREIGN_KEY_PARENT = 1452;
    private static final String SELECT = """
            SELECT s.student_id, s.student_no, s.major_id, s.degree_level, s.year_of_study, s.class_name
            FROM STUDENT s
            """;
    private final JdbcConnectionProvider jdbc;

    public JdbcStudentRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public void insert(Student student) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    INSERT INTO STUDENT (student_id, student_no, major_id, degree_level, year_of_study, class_name)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """)) {
                statement.setLong(1, student.id().value());
                statement.setLong(2, student.studentNo().value());
                statement.setLong(3, student.majorId().value());
                statement.setString(4, student.degreeLevel().name());
                statement.setInt(5, student.yearOfStudy().value());
                statement.setString(6, student.className());
                JdbcWrites.insert(statement);
            } catch (SQLException failure) {
                throw translateMajorReference(failure);
            }
            return null;
        });
    }

    @Override
    public Optional<Student> findById(UserId id) {
        return find(SELECT + "WHERE s.student_id = ?", id.value());
    }

    @Override
    public Optional<Student> findByStudentNumber(StudentNumber number) {
        return find(SELECT + "WHERE s.student_no = ?", number.value());
    }

    @Override
    public void update(Student student) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE STUDENT SET major_id = ?, degree_level = ?, year_of_study = ?, class_name = ?
                    WHERE student_id = ?
                    """)) {
                long id = student.id().value();
                statement.setLong(1, student.majorId().value());
                statement.setString(2, student.degreeLevel().name());
                statement.setInt(3, student.yearOfStudy().value());
                statement.setString(4, student.className());
                statement.setLong(5, id);
                JdbcWrites.update(statement, statements, "SELECT 1 FROM STUDENT WHERE student_id = ? FOR UPDATE", id);
            } catch (SQLException failure) {
                throw translateMajorReference(failure);
            }
            return null;
        });
    }

    private static SQLException translateMajorReference(SQLException failure) {
        if (failure.getErrorCode() == MISSING_FOREIGN_KEY_PARENT
                && failure.getMessage() != null && failure.getMessage().contains("fk_student_major")) {
            throw new ApplicationException(ApplicationErrorCode.CONFLICT,
                    "The student profile's major no longer exists.");
        }
        return failure;
    }

    private Optional<Student> find(String sql, long value) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setLong(1, value);
                return JdbcResults.one(statement, JdbcStudentRepository::map);
            }
        });
    }

    private static Student map(ResultSet row) throws SQLException {
        return new Student(new UserId(row.getLong("student_id")), new StudentNumber(row.getLong("student_no")),
                new MajorId(row.getLong("major_id")), DegreeLevel.valueOf(row.getString("degree_level")),
                new YearOfStudy(row.getInt("year_of_study")), row.getString("class_name"));
    }
}
