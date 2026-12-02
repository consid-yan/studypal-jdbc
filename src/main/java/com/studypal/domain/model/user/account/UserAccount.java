package com.studypal.domain.model.user.account;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.UserId;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public class UserAccount {
    private final UserId id;
    private final Username username;
    private EmailAddress email;
    private PasswordHash passwordHash;
    private String fullName;
    private final Role role;
    private final Instant createdAt;
    private PhoneNumber phone;
    private AccountStatus status;

    public UserAccount(UserId id, Username username, EmailAddress email, PasswordHash passwordHash,
                       String fullName, Role role, Instant createdAt, PhoneNumber phone, AccountStatus status) {
        this.id = Objects.requireNonNull(id, "id");
        this.username = Objects.requireNonNull(username, "username");
        this.email = Objects.requireNonNull(email, "email");
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
        this.fullName = requireFullName(fullName);
        this.role = Objects.requireNonNull(role, "role");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.phone = phone;
        this.status = Objects.requireNonNull(status, "status");
    }

    public UserId getId() {
        return id;
    }

    public Username getUsername() {
        return username;
    }

    public EmailAddress getEmail() {
        return email;
    }

    public PasswordHash getPasswordHash() {
        return passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public Role getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Optional<PhoneNumber> getPhone() {
        return Optional.ofNullable(phone);
    }

    public AccountStatus getStatus() {
        return status;
    }

    public void changeEmail(EmailAddress email) {
        this.email = Objects.requireNonNull(email, "email");
    }

    public void changePassword(PasswordHash passwordHash) {
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
    }

    public void changePhone(PhoneNumber phone) {
        this.phone = Objects.requireNonNull(phone, "phone");
    }

    public void removePhone() {
        phone = null;
    }

    public void rename(String fullName) {
        this.fullName = requireFullName(fullName);
    }

    public void disable() {
        status = AccountStatus.DISABLED;
    }

    public void enable() {
        status = AccountStatus.ACTIVE;
    }

    private static String requireFullName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Full name must not be blank");
        }
        return fullName;
    }
}
