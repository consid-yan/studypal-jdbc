package com.studypal.domain.model.user.account;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public record EmailAddress(String value) {
    private static final Pattern EMAIL_FORMAT = Pattern.compile("[^@\\p{javaWhitespace}]+@[^@\\p{javaWhitespace}]+");

    public EmailAddress {
        if (value == null || !EMAIL_FORMAT.matcher(value).matches()
                || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Invalid email address");
        }
    }
}
