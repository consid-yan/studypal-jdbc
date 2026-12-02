package com.studypal.domain.model.user.account;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

import java.util.regex.Pattern;

public record PhoneNumber(String value) {
    private static final Pattern PHONE_FORMAT = Pattern.compile("\\+?[(). -]*[0-9][0-9(). -]*");

    public PhoneNumber {
        String number = value == null ? "" : value.strip();
        if (!PHONE_FORMAT.matcher(number).matches()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Invalid phone number");
        }
        value = number;
    }
}
