package com.studypal.application.account.port;

import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.admin.AdminNumber;

import java.util.Optional;

/** Administrator profiles share the account's identity. */
public interface AdminRepository {
    void insert(Admin admin);

    Optional<Admin> findById(UserId id);

    Optional<Admin> findByAdminNumber(AdminNumber adminNumber);

    /** Persists department and position for the existing profile. */
    void update(Admin admin);
}
