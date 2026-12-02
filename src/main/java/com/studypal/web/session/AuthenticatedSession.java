package com.studypal.web.session;

import com.studypal.domain.id.UserId;

import java.util.Objects;

public record AuthenticatedSession(UserId userId, String credentialVersion) {
    public AuthenticatedSession {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(credentialVersion, "credentialVersion");
    }
}
