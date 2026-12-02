package com.studypal.infrastructure.persistence.jdbc.account;

import com.studypal.application.account.query.AdministrativeDashboardQueries;
import com.studypal.application.account.query.AdministrativeDashboardStatistics;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;

public final class JdbcAdministrativeDashboardQueries implements AdministrativeDashboardQueries {
    private final JdbcConnectionProvider jdbc;

    public JdbcAdministrativeDashboardQueries(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public AdministrativeDashboardStatistics getStatistics() {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT COUNT(CASE WHEN ua.role = 'STUDENT' THEN 1 END) AS student_count,
                           COUNT(CASE WHEN ua.role = 'LECTURER' THEN 1 END) AS lecturer_count,
                           COUNT(CASE WHEN ua.role = 'ADMIN' THEN 1 END) AS administrator_count,
                           COUNT(CASE WHEN ua.status = 'ACTIVE' THEN 1 END) AS active_account_count,
                           (SELECT COUNT(*) FROM COURSE) AS course_count,
                           (SELECT COUNT(*) FROM COURSE WHERE status = 'ACTIVE') AS active_course_count,
                           (SELECT COUNT(*) FROM ASSIGNMENT) AS assignment_count,
                           (SELECT COUNT(*) FROM ASSIGNMENT WHERE status = 'PUBLISHED') AS published_assignment_count,
                           (SELECT COUNT(*) FROM ENROLLMENT) AS enrollment_count,
                           (SELECT COUNT(*) FROM ENROLLMENT e WHERE e.status = 'ACTIVE') AS active_enrollment_count
                    FROM USER_ACCOUNT ua
                    """)) {
                return JdbcResults.one(statement, row -> new AdministrativeDashboardStatistics(
                        row.getLong("student_count"), row.getLong("lecturer_count"), row.getLong("administrator_count"),
                        row.getLong("course_count"), row.getLong("assignment_count"),
                        row.getLong("active_enrollment_count"), row.getLong("active_account_count"),
                        row.getLong("active_course_count"), row.getLong("published_assignment_count"),
                        row.getLong("enrollment_count")))
                        .orElseThrow(() -> new SQLException("Administrative statistics did not return a row."));
            }
        });
    }
}
