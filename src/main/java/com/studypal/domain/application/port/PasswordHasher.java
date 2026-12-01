package com.studypal.domain.application.port;

import com.studypal.domain.model.user.account.PasswordHash;

public interface PasswordHasher {

    PasswordHash hash(String rawPassword);

    boolean verify(
            String rawPassword,
            PasswordHash passwordHash
    );
}
