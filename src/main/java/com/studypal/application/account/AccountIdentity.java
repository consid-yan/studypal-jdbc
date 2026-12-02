package com.studypal.application.account;

import com.studypal.application.access.Actor;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;

/** Current authenticated identity without credentials. */
public record AccountIdentity(UserId userId, Username username, Role role) {
    static AccountIdentity from(UserAccount account) {
        return new AccountIdentity(account.getId(), account.getUsername(), account.getRole());
    }

    public Actor actor() {
        return new Actor(userId);
    }
}
