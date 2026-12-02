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
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProviderException;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

public final class PasswordSecurityChecks {
    private static final Pattern BASELINE = Pattern.compile(
            "\\$argon2id\\$v=19\\$m=19456,t=2,p=1\\$([A-Za-z0-9+/]{22})\\$[A-Za-z0-9+/]{43}");

    public static void main(String[] args) throws Exception {
        PasswordHasher hasher = new Argon2PasswordHasher();
        String password = " test-🔐-" + "a".repeat(1024) + "x ";
        PasswordHash first = hasher.hash(password);
        PasswordHash second = hasher.hash(password);
        var firstFields = BASELINE.matcher(first.value());
        var secondFields = BASELINE.matcher(second.value());
        check(firstFields.matches() && secondFields.matches(), "Use the expected Argon2id PHC format and parameters.");
        check(!firstFields.group(1).equals(secondFields.group(1)), "Generate a fresh salt for each hash.");
        check(hasher.verify(password, first) && hasher.verify(password, second), "Verify newly created hashes.");
        check(!hasher.verify(password.replace("x", "y"), first), "Detect a password difference beyond 1024 characters.");
        check(!hasher.verify(password.strip(), first), "Preserve leading and trailing spaces.");

        String alternate = Argon2Function.getInstance(12_288, 3, 1, 32, Argon2.ID)
                .hash(password.getBytes(StandardCharsets.UTF_8), new byte[16]).getResult();
        check(hasher.verify(password, new PasswordHash(alternate)), "Verify another supported encoded cost profile.");

        String encoded = first.value();
        expectInvalidHash(() -> hasher.verify(password, null));
        for (String invalid : new String[]{"not-an-encoded-hash", password,
                encoded.replace("argon2id", "argon2i"), encoded.replace("argon2id", "argon2d"),
                encoded.replace("v=19", "v=16"), encoded.replace("m=19456", "m=2147483647"),
                encoded.replace("m=19456", "m=65536"), encoded.replace("t=2", "t=99"),
                encoded.replace("p=1", "p=16"), encoded.replace(firstFields.group(1), "A".repeat(13)),
                encoded.replace(firstFields.group(1), "A".repeat(21) + "B"), encoded + "=", encoded + "A".repeat(255)}) {
            expectInvalidHash(() -> hasher.verify(password, new PasswordHash(invalid)));
        }
        for (String invalid : new String[]{null, "", " \t\u2003", "\ud800"}) {
            expectInvalidInput(() -> hasher.hash(invalid));
            expectInvalidInput(() -> hasher.verify(invalid, first));
        }
        checkCryptoFailure();
        checkDemoHashes(hasher);
        System.out.println("Passed password security checks, including all nine demo accounts.");
    }

    private static void checkCryptoFailure() {
        String sensitive = "synthetic-sensitive-data";
        SecureRandom failingRandom = new SecureRandom() {
            @Override
            public void nextBytes(byte[] bytes) {
                throw new ProviderException(sensitive);
            }
        };
        try {
            new Argon2PasswordHasher(failingRandom).hash(sensitive);
            throw new AssertionError("Expected a password hashing failure.");
        } catch (ApplicationException failure) {
            check(failure.code() == ApplicationErrorCode.PASSWORD_HASHING_FAILURE,
                    "Distinguish technical failures from incorrect passwords and corrupt hashes.");
            check(failure.getCause() != null && failure.getCause().getMessage().contains("ProviderException"),
                    "Preserve the cryptographic failure type for diagnostics.");
            checkRedaction(failure, sensitive);
        }
    }

    private static void checkDemoHashes(PasswordHasher hasher) throws Exception {
        String sql = Files.readString(Path.of("sql/demo-data.sql"));
        var rows = Pattern.compile("INSERT INTO USER_ACCOUNT [^;]+;").matcher(sql);
        check(rows.find(), "Find the demo account insert.");
        var fields = Pattern.compile("^\\s*\\(\\d+, '[^']+', '[^']+', '([^']+)'", Pattern.MULTILINE)
                .matcher(rows.group());
        Set<String> salts = new HashSet<>();
        while (fields.find()) {
            String encoded = fields.group(1);
            var format = BASELINE.matcher(encoded);
            check(format.matches(), "Each demo account uses the selected Argon2id profile.");
            check(salts.add(format.group(1)), "Each demo account has an independent salt.");
            check(hasher.verify("StudyPal-Demo-2026!", new PasswordHash(encoded)), "Verify the demo account fixture.");
        }
        check(salts.size() == 9, "Exercise every demo account hash.");
    }

    private static void expectInvalidHash(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Expected the stored hash to be rejected.");
        } catch (ApplicationException failure) {
            check(failure.code() == ApplicationErrorCode.PERSISTENCE_FAILURE
                            && failure.getCause() instanceof InfrastructureException cause
                            && cause.code() == InfrastructureErrorCode.DATA_INTEGRITY_FAILURE,
                    "Report stored hash corruption as a persistence failure.");
            checkRedaction(failure, "$argon2");
        }
    }

    private static void expectInvalidInput(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Expected invalid password input to be rejected.");
        } catch (DomainException failure) {
            check(failure.code() == DomainErrorCode.INVALID_VALUE, "Report invalid supplied passwords as invalid input.");
        }
    }

    private static void checkRedaction(Throwable failure, String sensitive) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            check(cause.getMessage() == null || !cause.getMessage().contains(sensitive), "Redact sensitive diagnostics.");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
