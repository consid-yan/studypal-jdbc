package com.studypal.service;

import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;
import com.studypal.util.DBUtils;

import java.sql.*;

public class AuthService {

    public UserAccount authenticate(String account, String password) throws SQLException {
        String sql = "SELECT * FROM USER_ACCOUNT WHERE username = ? OR email = ?";
        try (Connection conn = DBUtils.getConnection();
            PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, account);
            ps.setString(2, account);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && password != null && password.equals(rs.getString("password_hash"))) {
                    return UserAccountRow.read(rs);
                }
            }
        }
        return null;
    }

    public LecturerDetails getLecturerDetail(Long userId) throws SQLException {
        String sql = "SELECT l.lecturer_id, l.employee_no, l.department, l.title, l.office, u.full_name " +
                     "FROM LECTURER l JOIN USER_ACCOUNT u ON l.lecturer_id = u.user_id " +
                     "WHERE l.lecturer_id = ?";
        try (Connection conn = DBUtils.getConnection();
            PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return LecturerDetails.read(rs);
                }
            }
        }
        return null;
    }

    public StudentDetails getStudentDetail(Long userId) throws SQLException {
        String sql = "SELECT * FROM STUDENT WHERE student_id = ?";
        try (Connection conn = DBUtils.getConnection();
            PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new StudentDetails(rs.getLong("student_id"),
                            rs.getString("student_no"),
                            rs.getString("major"),
                            rs.getString("grade"),
                            rs.getString("class_name"));
                }
            }
        }
        return null;
    }

    public AdminDetails getAdminDetail(Long userId) throws SQLException {
        String sql = "SELECT * FROM ADMIN WHERE admin_id = ?";
        try (Connection conn = DBUtils.getConnection();
            PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new AdminDetails(rs.getLong("admin_id"),
                            rs.getString("admin_no"),
                            rs.getString("department"),
                            rs.getString("position"));
                }
            }
        }
        return null;
    }

    /**
     * Register a student account.
     * @return null indicates successful registration; a non-null string indicates an error message
     */
    public String registerStudent(String username, String email, String password,
                                  String fullName, String phone) throws SQLException {
        Username accountUsername;
        EmailAddress accountEmail;
        PhoneNumber accountPhone;
        try {
            accountUsername = new Username(username);
            accountEmail = new EmailAddress(email);
            accountPhone = UserAccountRow.optionalPhone(phone);
        } catch (IllegalArgumentException e) {
            return e.getMessage() + ".";
        }
        if (fullName == null || fullName.isBlank()) {
            return "Full name must not be blank.";
        }
        if (password == null || password.isBlank()) {
            return "Password must not be blank.";
        }

        Connection conn = null;
        try {
            conn = DBUtils.getConnection();

            // Check if the username and email address already exist
            String checkSql = "SELECT username, email FROM USER_ACCOUNT WHERE username = ? OR email = ?";
            try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
                ps.setString(1, accountUsername.value());
                ps.setString(2, accountEmail.value());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (username.equals(rs.getString("username"))) {
                            return "Username '" + username + "' is already taken.";
                        }
                        if (email.equalsIgnoreCase(rs.getString("email"))) {
                            return "Email '" + email + "' is already registered.";
                        }
                    }
                }
            }

            conn.setAutoCommit(false);

            String sqlUser = "INSERT INTO USER_ACCOUNT (username, email, password_hash, full_name, role, phone) VALUES (?, ?, ?, ?, 'STUDENT', ?)";
            try (PreparedStatement ps = conn.prepareStatement(sqlUser, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, accountUsername.value());
                ps.setString(2, accountEmail.value());
                ps.setString(3, password);
                ps.setString(4, fullName);
                ps.setString(5, accountPhone == null ? null : accountPhone.value());
                ps.executeUpdate();
                ResultSet rs = ps.getGeneratedKeys();
                if (!rs.next()) {
                    conn.rollback();
                    return "Unable to create account. Please try again.";
                }
                long userId = rs.getLong(1);
                rs.close();

                String studentNo = "STU" + userId;
                String sqlStudent = "INSERT INTO STUDENT (student_id, student_no, major, grade) VALUES (?, ?, 'Undeclared', 'Stage 1')";
                try (PreparedStatement ps2 = conn.prepareStatement(sqlStudent)) {
                    ps2.setLong(1, userId);
                    ps2.setString(2, studentNo);
                    ps2.executeUpdate();
                }

                conn.commit();
                return null; // null = Registration successful, no errors
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } finally {
            if (conn != null) {
                conn.setAutoCommit(true);
                conn.close();
            }
        }
    }

    // Role details use the current schema's text identifiers and profile fields.
    public record LecturerDetails(long lecturerId, String employeeNo, String department, String title,
                                  String office, String fullName) {
        static LecturerDetails read(ResultSet row) throws SQLException {
            return new LecturerDetails(row.getLong("lecturer_id"),
                    row.getString("employee_no"),
                    row.getString("department"),
                    row.getString("title"),
                    row.getString("office"),
                    row.getString("full_name"));
        }
    }

    public record StudentDetails(long studentId, String studentNo, String major, String grade, String className) {}

    public record AdminDetails(long adminId, String adminNo, String department, String position) {}
}
