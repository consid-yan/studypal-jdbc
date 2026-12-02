package com.studypal.infrastructure.persistence.jdbc.account;

import com.studypal.application.account.port.AdminRepository;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;
import com.studypal.infrastructure.persistence.jdbc.JdbcWrites;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;

public final class JdbcAdminRepository implements AdminRepository {
    private static final String SELECT = """
            SELECT ad.admin_id, ad.admin_no, ad.department, ad.position
            FROM ADMIN ad
            """;
    private final JdbcConnectionProvider jdbc;

    public JdbcAdminRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public void insert(Admin admin) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    INSERT INTO ADMIN (admin_id, admin_no, department, position)
                    VALUES (?, ?, ?, ?)
                    """)) {
                statement.setLong(1, admin.id().value());
                statement.setLong(2, admin.adminNo().value());
                statement.setString(3, admin.department().name());
                statement.setString(4, admin.position());
                JdbcWrites.insert(statement);
            }
            return null;
        });
    }

    @Override
    public Optional<Admin> findById(UserId id) {
        return find(SELECT + "WHERE ad.admin_id = ?", id.value());
    }

    @Override
    public Optional<Admin> findByAdminNumber(AdminNumber number) {
        return find(SELECT + "WHERE ad.admin_no = ?", number.value());
    }

    @Override
    public void update(Admin admin) {
        jdbc.write(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE ADMIN SET department = ?, position = ?
                    WHERE admin_id = ?
                    """)) {
                long id = admin.id().value();
                statement.setString(1, admin.department().name());
                statement.setString(2, admin.position());
                statement.setLong(3, id);
                JdbcWrites.update(statement, statements, "SELECT 1 FROM ADMIN WHERE admin_id = ? FOR UPDATE", id);
            }
            return null;
        });
    }

    private Optional<Admin> find(String sql, long value) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setLong(1, value);
                return JdbcResults.one(statement, JdbcAdminRepository::map);
            }
        });
    }

    private static Admin map(ResultSet row) throws SQLException {
        return new Admin(new UserId(row.getLong("admin_id")), new AdminNumber(row.getLong("admin_no")),
                new Department(row.getString("department")), row.getString("position"));
    }
}
