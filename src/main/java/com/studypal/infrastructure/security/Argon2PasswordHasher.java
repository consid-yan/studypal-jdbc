package com.studypal.infrastructure.security;

import com.password4j.Argon2Function;
import com.password4j.types.Argon2;
import com.studypal.application.account.port.PasswordHasher;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Argon2PasswordHasher implements PasswordHasher {
    private static final int MEMORY_KIB = 19_456;
    private static final int ITERATIONS = 2;
    private static final int PARALLELISM = 1;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;
    private static final int MAX_ENCODED_LENGTH = 255;
    private static final Pattern ENCODED = Pattern.compile(
            "\\$argon2id\\$v=19\\$m=([1-9][0-9]{0,4}),t=([1-9]),p=" + PARALLELISM
                    + "\\$([A-Za-z0-9+/]{11,43})\\$([A-Za-z0-9+/]{43})");
    // Generate once at startup with the same parameters as new credentials.
    private static final PasswordHash DUMMY_HASH = new Argon2PasswordHasher().hash("StudyPal dummy verification");
    private final SecureRandom random;

    public Argon2PasswordHasher() {
        this(new SecureRandom());
    }

    Argon2PasswordHasher(SecureRandom random) {
        this.random = random;
    }

    @Override
    public PasswordHash hash(String password) {
        byte[] passwordBytes = passwordBytes(password);
        try {
            byte[] salt = new byte[SALT_BYTES];
            random.nextBytes(salt);
            Argon2Function function = Argon2Function.getInstance(MEMORY_KIB, ITERATIONS, PARALLELISM,
                    HASH_BYTES, Argon2.ID);
            return new PasswordHash(function.hash(passwordBytes, salt).getResult());
        } catch (RuntimeException failure) {
            throw cryptoFailure(failure);
        } finally {
            Arrays.fill(passwordBytes, (byte) 0);
        }
    }

    @Override
    public boolean verify(String password, PasswordHash hash) {
        credentialVersion(hash);
        byte[] passwordBytes = passwordBytes(password);
        try {
            Argon2Function function = Argon2Function.getInstanceFromHash(hash.value());
            return function.check(passwordBytes, hash.value().getBytes(StandardCharsets.US_ASCII));
        } catch (RuntimeException failure) {
            throw cryptoFailure(failure);
        } finally {
            Arrays.fill(passwordBytes, (byte) 0);
        }
    }

    @Override
    public void verifyDummy(String password) {
        verify(password, DUMMY_HASH);
    }

    private static byte[] passwordBytes(String password) {
        if (password == null || password.isBlank() || !StandardCharsets.UTF_8.newEncoder().canEncode(password)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Password must be nonblank and valid Unicode.");
        }
        return password.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String credentialVersion(PasswordHash hash) {
        if (hash == null || hash.value().length() > MAX_ENCODED_LENGTH) {
            throw invalidStoredHash();
        }
        Matcher fields = ENCODED.matcher(hash.value());
        if (!fields.matches()) {
            throw invalidStoredHash();
        }
        int memory = Integer.parseInt(fields.group(1));
        int iterations = Integer.parseInt(fields.group(2));
        // Password4j retains a memory buffer for every distinct parameter profile it instantiates.
        boolean supportedCost = (memory == MEMORY_KIB && iterations == ITERATIONS)
                || (memory == 12_288 && iterations == 3);
        if (!supportedCost || !isCanonicalBase64(fields.group(3), 8, 32)
                || !isCanonicalBase64(fields.group(4), HASH_BYTES, HASH_BYTES)) {
            throw invalidStoredHash();
        }
        // A fresh 128-bit salt is generated for each replacement. The verifier is never returned.
        return fields.group(3);
    }

    private static boolean isCanonicalBase64(String value, int minBytes, int maxBytes) {
        if (value.length() % 4 == 1) {
            return false;
        }
        byte[] decoded = Base64.getDecoder().decode(value);
        return decoded.length >= minBytes && decoded.length <= maxBytes
                && Base64.getEncoder().withoutPadding().encodeToString(decoded).equals(value);
    }

    private static ApplicationException invalidStoredHash() {
        String message = "Stored password hash is malformed or unsupported.";
        return new ApplicationException(ApplicationErrorCode.PERSISTENCE_FAILURE, message,
                new InfrastructureException(InfrastructureErrorCode.DATA_INTEGRITY_FAILURE, message));
    }

    private static ApplicationException cryptoFailure(RuntimeException cause) {
        // Library diagnostics can contain caller data. Retain the failure type only.
        return new ApplicationException(ApplicationErrorCode.PASSWORD_HASHING_FAILURE, "Password hashing failed.",
                new IllegalStateException("Password4j failure (" + cause.getClass().getSimpleName() + ")."));
    }
}
