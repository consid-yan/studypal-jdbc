package com.studypal.infrastructure.persistence.jdbc.account;

import com.studypal.application.account.AccountIdentity;
import com.studypal.application.account.AccountService.Profile;
import com.studypal.application.account.query.AccountDirectoryQueries;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.domain.model.user.lecturer.AcademicTitle;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.domain.model.user.lecturer.Lecturer;
import com.studypal.domain.model.user.student.DegreeLevel;
import com.studypal.domain.model.user.student.Student;
import com.studypal.domain.model.user.student.StudentNumber;
import com.studypal.domain.model.user.student.YearOfStudy;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.getInstant;

public final class JdbcAccountDirectoryQueries implements AccountDirectoryQueries {
    private final JdbcConnectionProvider jdbc;

    public JdbcAccountDirectoryQueries(JdbcConnectionProvider jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Entry> findAccounts(Role role, AccountStatus status, String keyword, UserId after, int limit) {
        var sql = new StringBuilder("""
                SELECT user_id, username, full_name, email, phone, role, status
                FROM USER_ACCOUNT WHERE user_id > ?
                """);
        List<Object> values = new ArrayList<>();
        values.add(after == null ? 0L : after.value());
        if (role != null) {
            sql.append(" AND role = ?");
            values.add(role.name());
        }
        if (status != null) {
            sql.append(" AND status = ?");
            values.add(status.name());
        }
        if (keyword != null) {
            sql.append(" AND (LOCATE(?, full_name) > 0 OR LOCATE(?, username) > 0 OR LOCATE(?, email) > 0)");
            values.addAll(List.of(keyword, keyword, keyword));
        }
        sql.append(" ORDER BY user_id LIMIT ?");
        values.add(limit);
        return jdbc.read(statements -> {
            try (var statement = statements.prepareStatement(sql.toString())) {
                for (int i = 0; i < values.size(); i++) {
                    statement.setObject(i + 1, values.get(i));
                }
                return JdbcResults.list(statement, row -> new Entry(new UserId(row.getLong("user_id")),
                        row.getString("username"), row.getString("full_name"), row.getString("email"),
                        row.getString("phone"), Role.valueOf(row.getString("role")),
                        AccountStatus.valueOf(row.getString("status"))));
            }
        });
    }

    @Override
    public Optional<Detail> findAccount(UserId id) {
        return jdbc.read(statements -> {
            try (var statement = statements.prepareStatement("""
                    SELECT u.user_id, u.username, u.full_name, u.email, u.phone, u.role, u.status, u.created_at,
                           s.student_no, s.major_id, s.degree_level, s.year_of_study, s.class_name,
                           l.employee_no, l.department AS lecturer_department, l.title, l.office,
                           a.admin_no, a.department AS admin_department, a.position
                    FROM USER_ACCOUNT u
                    LEFT JOIN STUDENT s ON s.student_id = u.user_id
                    LEFT JOIN LECTURER l ON l.lecturer_id = u.user_id
                    LEFT JOIN ADMIN a ON a.admin_id = u.user_id
                    WHERE u.user_id = ?
                    """)) {
                statement.setLong(1, id.value());
                return JdbcResults.one(statement, JdbcAccountDirectoryQueries::detail);
            }
        });
    }

    @Override
    public List<EligibleLecturer> findEligibleLecturers(UserId after, int limit) {
        return jdbc.read(statements -> {
            try (var statement = statements.prepareStatement("""
                    SELECT u.user_id, u.full_name, l.department
                    FROM USER_ACCOUNT u JOIN LECTURER l ON l.lecturer_id = u.user_id
                    WHERE u.role = 'LECTURER' AND u.status = 'ACTIVE' AND u.user_id > ?
                    ORDER BY u.user_id LIMIT ?
                    """)) {
                statement.setLong(1, after == null ? 0L : after.value());
                statement.setInt(2, limit);
                return JdbcResults.list(statement, row -> new EligibleLecturer(new UserId(row.getLong("user_id")),
                        row.getString("full_name"), row.getString("department")));
            }
        });
    }

    private static Detail detail(ResultSet row) throws SQLException {
        UserId id = new UserId(row.getLong("user_id"));
        Role role = Role.valueOf(row.getString("role"));
        var identity = new AccountIdentity(id, new Username(row.getString("username")), role);
        var profile = new Profile(identity, new EmailAddress(row.getString("email")), row.getString("full_name"),
                Optional.ofNullable(row.getString("phone")).map(PhoneNumber::new),
                AccountStatus.valueOf(row.getString("status")), getInstant(row, "created_at"));
        return switch (role) {
            case STUDENT -> new Detail(profile, new Student(id, new StudentNumber(row.getLong("student_no")),
                    new MajorId(row.getLong("major_id")), DegreeLevel.valueOf(row.getString("degree_level")),
                    new YearOfStudy(row.getInt("year_of_study")), row.getString("class_name")), null, null);
            case LECTURER -> {
                String title = row.getString("title");
                yield new Detail(profile, null, new Lecturer(id, new EmployeeNumber(row.getLong("employee_no")),
                        new Department(row.getString("lecturer_department")),
                        title == null ? null : AcademicTitle.valueOf(title), row.getString("office")), null);
            }
            case ADMIN -> new Detail(profile, null, null, new Admin(id, new AdminNumber(row.getLong("admin_no")),
                    new Department(row.getString("admin_department")), row.getString("position")));
        };
    }
}
