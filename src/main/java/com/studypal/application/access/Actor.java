package com.studypal.application.access;

import com.studypal.domain.id.UserId;
import java.util.Objects;

/** Authenticated identity supplied by the trusted request boundary. */
public record Actor(UserId userId) {
    public Actor {
        Objects.requireNonNull(userId, "userId");
    }
}
