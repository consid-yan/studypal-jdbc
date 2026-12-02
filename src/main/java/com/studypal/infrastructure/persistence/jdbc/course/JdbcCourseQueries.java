package com.studypal.infrastructure.persistence.jdbc.course;

import com.studypal.application.course.query.CourseProgress;
import com.studypal.application.course.query.CourseQueries;
import com.studypal.application.course.query.CourseSummary;
import com.studypal.application.course.query.LecturerCourseStatistics;
import com.studypal.application.course.query.LecturerDashboard;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.AcademicYear;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.course.Semester;
import com.studypal.domain.model.course.Term;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.Role;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ArrayList;

import static com.studypal.application.course.query.CourseWorkspace.*;
import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.getInstant;

public final class JdbcCourseQueries implements CourseQueries {
    private static final String SUMMARY_SELECT = """
            SELECT c.course_id, c.course_code, c.course_name, c.academic_year_start, c.term, c.status,
                   ua.full_name AS lecturer_name, COUNT(e.enrollment_id) AS active_enrollment_count
            FROM COURSE c
            JOIN USER_ACCOUNT ua ON ua.user_id = c.lecturer_id
            LEFT JOIN ENROLLMENT e ON e.course_id = c.course_id AND e.status = 'ACTIVE'
            """;
    private static final String SUMMARY_GROUPING = """
            GROUP BY c.course_id, c.course_code, c.course_name, c.academic_year_start, c.term, c.status, ua.full_name
            ORDER BY c.course_id
            """;
    private final JdbcConnectionProvider jdbc;

    public JdbcCourseQueries(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public List<CourseProgress> findStudentCourseProgress(UserId studentId) {
        return findStudentCourseProgress(studentId, false);
    }

    @Override
    public List<CourseProgress> findCurrentStudentCourseProgress(UserId studentId) {
        return findStudentCourseProgress(studentId, true);
    }

    private List<CourseProgress> findStudentCourseProgress(UserId studentId, boolean currentOnly) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT c.course_id, c.course_code, c.course_name, c.academic_year_start, c.term,
                           ua.full_name AS lecturer_name, COUNT(a.assignment_id) AS total_assignments,
                           COUNT(CASE WHEN ap.status = 'COMPLETED' THEN 1 END) AS completed_assignments,
                           COUNT(CASE WHEN ap.status = 'BLOCKED' THEN 1 END) AS blocked_assignments
                    FROM ENROLLMENT e
                    JOIN COURSE c ON c.course_id = e.course_id
                    JOIN USER_ACCOUNT ua ON ua.user_id = c.lecturer_id
                    LEFT JOIN ASSIGNMENT a ON a.course_id = c.course_id AND a.status = 'PUBLISHED'
                    LEFT JOIN ASSIGNMENT_PROGRESS ap ON ap.assignment_id = a.assignment_id
                        AND ap.student_id = e.student_id
                    WHERE e.student_id = ? AND e.status = 'ACTIVE' AND (? = FALSE OR c.status = 'ACTIVE')
                    GROUP BY c.course_id, c.course_code, c.course_name, c.academic_year_start, c.term, ua.full_name
                    ORDER BY c.course_id
                    """)) {
                statement.setLong(1, studentId.value());
                statement.setBoolean(2, currentOnly);
                return JdbcResults.list(statement, JdbcCourseQueries::mapProgress);
            }
        });
    }

    @Override
    public List<CourseSummary> findAll() {
        return findSummaries("", null);
    }

    @Override
    public List<CourseSummary> findByCode(CourseCode code) {
        return findSummaries("WHERE c.course_code = ?\n", code.value());
    }

    @Override
    public List<CourseSummary> findByLecturerId(UserId lecturerId) {
        return findSummaries("WHERE c.lecturer_id = ?\n", lecturerId.value());
    }

    @Override
    public LecturerCourseStatistics findLecturerStatistics(UserId lecturerId) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    WITH lecturer_courses AS (
                        SELECT c.course_id FROM COURSE c WHERE c.lecturer_id = ?
                    )
                    SELECT (SELECT COUNT(*) FROM lecturer_courses) AS course_count,
                           (SELECT COUNT(*) FROM lecturer_courses lc
                            JOIN ENROLLMENT e ON e.course_id = lc.course_id
                            WHERE e.status = 'ACTIVE') AS active_enrollment_count,
                           (SELECT COUNT(*) FROM lecturer_courses lc
                            JOIN ASSIGNMENT a ON a.course_id = lc.course_id
                            WHERE a.status = 'PUBLISHED') AS published_assignment_count
                    """)) {
                statement.setLong(1, lecturerId.value());
                return JdbcResults.one(statement, row -> new LecturerCourseStatistics(row.getLong("course_count"),
                        row.getLong("active_enrollment_count"), row.getLong("published_assignment_count")))
                        .orElseThrow(() -> new SQLException("Lecturer statistics did not return a row."));
            }
        });
    }

    @Override
    public LecturerDashboard findLecturerDashboard(UserId lecturerId) {
        record DashboardRow(CourseSummary course, LecturerDashboard.PublishedAssignment assignment) { }
        var rows = jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT c.course_id, c.course_code, c.course_name, c.academic_year_start, c.term, c.status,
                           ua.full_name AS lecturer_name, COUNT(e.enrollment_id) AS active_enrollment_count,
                           a.assignment_id, a.title, a.deadline,
                           COUNT(CASE WHEN ap.status = 'COMPLETED' THEN 1 END) AS completed_count
                    FROM COURSE c
                    JOIN USER_ACCOUNT ua ON ua.user_id = c.lecturer_id
                    LEFT JOIN ASSIGNMENT a ON a.course_id = c.course_id AND a.status = 'PUBLISHED'
                    LEFT JOIN ENROLLMENT e ON e.course_id = c.course_id AND e.status = 'ACTIVE'
                    LEFT JOIN ASSIGNMENT_PROGRESS ap ON ap.assignment_id = a.assignment_id
                        AND ap.student_id = e.student_id
                    WHERE c.lecturer_id = ? AND c.status = 'ACTIVE'
                    GROUP BY c.course_id, c.course_code, c.course_name, c.academic_year_start, c.term, c.status,
                             ua.full_name, a.assignment_id, a.title, a.deadline
                    ORDER BY c.course_id, a.deadline, a.assignment_id
                    """)) {
                statement.setLong(1, lecturerId.value());
                return JdbcResults.list(statement, row -> {
                    long assignmentId = row.getLong("assignment_id");
                    var assignment = row.wasNull() ? null : new LecturerDashboard.PublishedAssignment(
                            new AssignmentId(assignmentId), row.getString("title"), getInstant(row, "deadline"),
                            row.getLong("completed_count"));
                    return new DashboardRow(mapSummary(row), assignment);
                });
            }
        });
        Map<CourseSummary, List<LecturerDashboard.PublishedAssignment>> byCourse = new LinkedHashMap<>();
        for (var row : rows) {
            var assignments = byCourse.computeIfAbsent(row.course(), ignored -> new ArrayList<>());
            if (row.assignment() != null) {
                assignments.add(row.assignment());
            }
        }
        return new LecturerDashboard(byCourse.entrySet().stream()
                .map(entry -> new LecturerDashboard.Course(entry.getKey(), entry.getValue())).toList());
    }

    @Override
    public List<Entry> findWorkspace(UserId viewer, Role role, String search, CourseStatus status,
                                     Participation participation, CourseId after, int limit) {
        var where = new StringBuilder("c.course_id > ?");
        List<Object> values = new ArrayList<>();
        values.add(after == null ? 0L : after.value());
        if (status != null) {
            where.append(" AND c.status = ?");
            values.add(status.name());
        }
        if (search != null && !search.isBlank()) {
            where.append(" AND (LOCATE(?, c.course_code) > 0 OR LOCATE(?, c.course_name) > 0)");
            values.addAll(List.of(search, search));
        }
        if (participation != null) {
            where.append(switch (participation) {
                case ENROLLED -> " AND own.status = 'ACTIVE'";
                case ASSISTANT -> " AND ta.assistant_id IS NOT NULL";
                case HISTORY -> " AND own.status IN ('WITHDRAWN', 'REMOVED')";
            });
        }
        return workspaceRows(viewer, role, where.toString(), values, limit);
    }

    @Override
    public Optional<Entry> findWorkspaceCourse(CourseId course, UserId viewer, Role role) {
        return workspaceRows(viewer, role, "c.course_id = ?", List.of(course.value()), 1).stream().findFirst();
    }

    private List<Entry> workspaceRows(UserId viewer, Role role, String where, List<Object> filters, int limit) {
        List<Object> values = new ArrayList<>();
        String relationships = "";
        String scope = "";
        String membership = "NULL AS enrollment_status, FALSE AS assistant";
        String visiblePublished = "TRUE";
        String completion = "0";
        switch (role) {
            case ADMIN -> { }
            case LECTURER -> {
                scope = " AND c.lecturer_id = ?";
                completion = """
                        (SELECT COUNT(*) FROM ASSIGNMENT a JOIN ASSIGNMENT_PROGRESS ap
                          ON ap.assignment_id = a.assignment_id AND ap.status = 'COMPLETED'
                          JOIN ENROLLMENT e ON e.course_id = c.course_id AND e.student_id = ap.student_id
                             AND e.status = 'ACTIVE'
                          WHERE a.course_id = c.course_id AND a.status = 'PUBLISHED')
                        """;
            }
            case STUDENT -> {
                relationships = """
                        LEFT JOIN ENROLLMENT own ON own.course_id = c.course_id AND own.student_id = ?
                        LEFT JOIN TEACHING_ASSISTANT_ASSIGNMENT ta ON ta.course_id = c.course_id AND ta.assistant_id = ?
                        """;
                values.addAll(List.of(viewer.value(), viewer.value()));
                scope = " AND (own.enrollment_id IS NOT NULL OR ta.assistant_id IS NOT NULL)";
                membership = "own.status AS enrollment_status, ta.assistant_id IS NOT NULL AS assistant";
                visiblePublished = "(c.enrollment_status = 'ACTIVE' OR c.assistant)";
                completion = """
                        CASE WHEN c.enrollment_status = 'ACTIVE' THEN
                          (SELECT COUNT(*) FROM ASSIGNMENT a JOIN ASSIGNMENT_PROGRESS ap
                           ON ap.assignment_id = a.assignment_id AND ap.status = 'COMPLETED'
                           WHERE a.course_id = c.course_id AND a.status = 'PUBLISHED' AND ap.student_id = ?)
                        ELSE 0 END
                        """;
            }
        }
        values.addAll(filters);
        if (role == Role.LECTURER) {
            values.add(viewer.value());
        }
        values.add(limit);
        if (role == Role.STUDENT) {
            values.add(viewer.value());
        }
        String sql = """
                WITH page AS (
                    SELECT c.course_id, c.course_code, c.course_name, c.academic_year_start, c.term, c.status,
                           c.lecturer_id, %s
                    FROM COURSE c
                    %s
                    WHERE %s%s
                    ORDER BY c.course_id LIMIT ?
                )
                SELECT c.*, ua.full_name AS lecturer_name,
                       (SELECT COUNT(*) FROM ENROLLMENT e
                        WHERE e.course_id = c.course_id AND e.status = 'ACTIVE') AS active_enrollment_count,
                       CASE WHEN %s THEN (SELECT COUNT(*) FROM ASSIGNMENT a
                        WHERE a.course_id = c.course_id AND a.status = 'PUBLISHED') ELSE 0 END AS published,
                       %s AS completed
                FROM page c JOIN USER_ACCOUNT ua ON ua.user_id = c.lecturer_id
                ORDER BY c.course_id
                """.formatted(membership, relationships, where, scope, visiblePublished, completion);
        return select(sql, values, row -> {
            var summary = mapSummary(row);
            String status = row.getString("enrollment_status");
            long published = row.getLong("published");
            long possible = switch (role) {
                case ADMIN -> 0;
                case LECTURER -> published * summary.activeEnrollmentCount();
                case STUDENT -> "ACTIVE".equals(status) ? published : 0;
            };
            return new Entry(summary, status == null ? null : EnrollmentStatus.valueOf(status),
                    row.getBoolean("assistant"), published, possible, row.getLong("completed"));
        });
    }

    @Override
    public StudentTotals findStudentTotals(UserId student) {
        long id = student.value();
        return jdbc.read(statements -> {
            try (var statement = statements.prepareStatement("""
                    SELECT COUNT(DISTINCT e.course_id) AS enrolled,
                           (SELECT COUNT(*) FROM TEACHING_ASSISTANT_ASSIGNMENT WHERE assistant_id = ?) AS assistant,
                           COUNT(a.assignment_id) AS published,
                           COUNT(CASE WHEN ap.status = 'COMPLETED' THEN 1 END) AS completed
                    FROM ENROLLMENT e
                    LEFT JOIN ASSIGNMENT a ON a.course_id = e.course_id AND a.status = 'PUBLISHED'
                    LEFT JOIN ASSIGNMENT_PROGRESS ap ON ap.assignment_id = a.assignment_id
                         AND ap.student_id = e.student_id
                    WHERE e.student_id = ? AND e.status = 'ACTIVE'
                    """)) {
                statement.setLong(1, id);
                statement.setLong(2, id);
                return JdbcResults.one(statement, row -> new StudentTotals(row.getLong("enrolled"),
                        row.getLong("assistant"), row.getLong("published"), row.getLong("completed")))
                        .orElseThrow(() -> new SQLException("Student totals did not return a row."));
            }
        });
    }

    @Override
    public List<Member> findRoster(CourseId course, RosterGroup group, EnrollmentStatus status,
                                   boolean includeAccountStatus, UserId after, int limit) {
        String statusColumn = includeAccountStatus ? "u.status" : "NULL";
        long cursor = after == null ? 0L : after.value();
        if (group == RosterGroup.ASSISTANTS) {
            return select("""
                    SELECT u.user_id, u.full_name, u.status AS account_status, a.assigned_at AS since
                    FROM TEACHING_ASSISTANT_ASSIGNMENT a JOIN USER_ACCOUNT u ON u.user_id = a.assistant_id
                    WHERE a.course_id = ? AND a.assistant_id > ? ORDER BY a.assistant_id LIMIT ?
                    """, List.of(course.value(), cursor, limit), row -> new Member(new UserId(row.getLong("user_id")),
                    row.getString("full_name"), AccountStatus.valueOf(row.getString("account_status")),
                    null, null, getInstant(row, "since"), null));
        }
        List<Object> values = new ArrayList<>(List.of(course.value(), cursor));
        if (status != null) {
            values.add(status.name());
        }
        values.add(limit);
        return select("""
                SELECT u.user_id, u.full_name, %s AS account_status, e.enrollment_id, e.status,
                       e.enrolled_at, e.deactivated_at
                FROM ENROLLMENT e JOIN USER_ACCOUNT u ON u.user_id = e.student_id
                WHERE e.course_id = ? AND e.student_id > ? %s ORDER BY e.student_id LIMIT ?
                """.formatted(statusColumn, status == null ? "" : "AND e.status = ?"), values, row -> {
            String accountStatus = row.getString("account_status");
            return new Member(new UserId(row.getLong("user_id")), row.getString("full_name"),
                    accountStatus == null ? null : AccountStatus.valueOf(accountStatus),
                    new EnrollmentId(row.getLong("enrollment_id")), EnrollmentStatus.valueOf(row.getString("status")),
                    getInstant(row, "enrolled_at"), getInstant(row, "deactivated_at"));
        });
    }

    @Override
    public List<Candidate> findAssistantCandidates(CourseId course, String search, UserId after, int limit) {
        long id = course.value();
        List<Object> values = new ArrayList<>(List.of(after == null ? 0L : after.value(), id, id));
        boolean searchByName = search != null && !search.isBlank();
        if (searchByName) {
            values.add(search);
        }
        values.add(limit);
        return select("""
                SELECT u.user_id, u.full_name
                FROM USER_ACCOUNT u JOIN STUDENT s ON s.student_id = u.user_id
                WHERE u.role = 'STUDENT' AND u.status = 'ACTIVE' AND u.user_id > ?
                  AND NOT EXISTS (SELECT 1 FROM ENROLLMENT e WHERE e.course_id = ?
                       AND e.student_id = u.user_id AND e.status = 'ACTIVE')
                  AND NOT EXISTS (SELECT 1 FROM TEACHING_ASSISTANT_ASSIGNMENT a WHERE a.course_id = ?
                       AND a.assistant_id = u.user_id)
                  %s
                ORDER BY u.user_id LIMIT ?
                """.formatted(searchByName ? "AND LOCATE(?, u.full_name) > 0" : ""), values,
                row -> new Candidate(new UserId(row.getLong("user_id")), row.getString("full_name")));
    }

    private <T> List<T> select(String sql, List<Object> values, JdbcResults.RowMapper<T> map) {
        return jdbc.read(statements -> {
            try (var statement = statements.prepareStatement(sql)) {
                for (int i = 0; i < values.size(); i++) {
                    statement.setObject(i + 1, values.get(i));
                }
                return JdbcResults.list(statement, map);
            }
        });
    }

    private List<CourseSummary> findSummaries(String where, Object value) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(SUMMARY_SELECT + where + SUMMARY_GROUPING)) {
                if (value != null) {
                    statement.setObject(1, value);
                }
                return JdbcResults.list(statement, JdbcCourseQueries::mapSummary);
            }
        });
    }

    private static CourseSummary mapSummary(ResultSet row) throws SQLException {
        return new CourseSummary(new CourseId(row.getLong("course_id")), new CourseCode(row.getString("course_code")),
                row.getString("course_name"), mapSemester(row), CourseStatus.valueOf(row.getString("status")),
                row.getString("lecturer_name"), row.getLong("active_enrollment_count"));
    }

    private static CourseProgress mapProgress(ResultSet row) throws SQLException {
        return new CourseProgress(new CourseId(row.getLong("course_id")), new CourseCode(row.getString("course_code")),
                row.getString("course_name"), mapSemester(row), row.getString("lecturer_name"),
                row.getInt("total_assignments"), row.getInt("completed_assignments"), row.getInt("blocked_assignments"));
    }

    private static Semester mapSemester(ResultSet row) throws SQLException {
        return new Semester(new AcademicYear(row.getInt("academic_year_start")), Term.valueOf(row.getString("term")));
    }
}
