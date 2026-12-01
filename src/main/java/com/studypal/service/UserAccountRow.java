package com.studypal.service;

import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

final class UserAccountRow {
    private UserAccountRow() {}

    static UserAccount read(ResultSet row) throws SQLException {
        long id = row.getLong("user_id");
        Timestamp createdAt = row.getTimestamp("created_at");
        if (createdAt == null) {
            throw new SQLException("Missing creation time for user account " + id);
        }

        try {
            // The current schema has no status column. Existing accounts are active.
            return new UserAccount(
                    new UserId(id),
                    new Username(row.getString("username")),
                    new EmailAddress(row.getString("email")),
                    new PasswordHash(row.getString("password_hash")),
                    row.getString("full_name"),
                    Role.valueOf(row.getString("role")),
                    createdAt.toInstant(),
                    optionalPhone(row.getString("phone")),
                    AccountStatus.ACTIVE
            );
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new SQLException("Invalid data for user account " + id, e);
        }
    }

    static PhoneNumber optionalPhone(String phone) {
        return phone == null || phone.isBlank() ? null : new PhoneNumber(phone);
    }
}
