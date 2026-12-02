package com.studypal.application.account.port;

import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.model.user.account.PasswordHash;

public interface PasswordHasher {

    /**
     * Encodes a password for storage. Call outside database write transactions where practical.
     * @throws DomainException if the supplied password is invalid
     * @throws ApplicationException if the hashing operation fails
     */
    PasswordHash hash(String password);

    /**
     * Returns whether a valid password matches a supported stored hash. Call without row locks.
     * @throws DomainException if the supplied password is invalid
     * @throws ApplicationException if the stored hash is invalid or verification fails technically
     */
    boolean verify(String password, PasswordHash hash);

    /** Performs one normal-cost verification and discards the result. Call without row locks. */
    void verifyDummy(String password);

    /** Returns a non-secret marker that changes with each newly generated hash. Validates the stored encoding. */
    String credentialVersion(PasswordHash hash);
}
