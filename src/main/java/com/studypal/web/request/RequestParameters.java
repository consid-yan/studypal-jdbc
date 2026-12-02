package com.studypal.web.request;

import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import jakarta.servlet.http.HttpServletRequest;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongFunction;

public final class RequestParameters {
    private final HttpServletRequest request;

    public RequestParameters(HttpServletRequest request) {
        this.request = request;
    }

    public void requireOnly(Set<String> allowed) {
        java.util.Enumeration<String> names;
        try {
            names = request.getParameterNames();
        } catch (IllegalStateException failure) {
            throw new RequestException(RequestErrorCode.MALFORMED_REQUEST, "The form or query could not be decoded.");
        }
        while (names.hasMoreElements()) {
            if (!allowed.contains(names.nextElement())) {
                throw new RequestException(RequestErrorCode.INVALID_PARAMETER, "Unexpected form field.");
            }
        }
    }

    public String requiredString(String name) {
        String value = single(name).orElseThrow(() -> missing(name));
        return nonBlank(name, value);
    }

    public Optional<String> optionalString(String name) {
        return single(name).filter(value -> !value.isBlank());
    }

    public long requiredPositiveLong(String name) {
        return parse(name, requiredString(name), RequestParameters::positiveLong);
    }

    public Optional<Long> optionalPositiveLong(String name) {
        return optional(name, RequestParameters::positiveLong);
    }

    public <T> T requiredId(String name, LongFunction<T> factory) {
        return factory.apply(requiredPositiveLong(name));
    }

    public <T> Optional<T> optionalId(String name, LongFunction<T> factory) {
        return optionalPositiveLong(name).map(factory::apply);
    }

    public int requiredInt(String name) {
        return parse(name, requiredString(name), Integer::parseInt);
    }

    public Optional<Integer> optionalInt(String name) {
        return optional(name, Integer::parseInt);
    }

    public boolean requiredBoolean(String name) {
        return parse(name, requiredString(name), RequestParameters::booleanValue);
    }

    public Optional<Boolean> optionalBoolean(String name) {
        return optional(name, RequestParameters::booleanValue);
    }

    public <T extends Enum<T>> T requiredEnum(String name, Class<T> type) {
        return parse(name, requiredString(name), value -> Enum.valueOf(type, value));
    }

    public <T extends Enum<T>> Optional<T> optionalEnum(String name, Class<T> type) {
        return optional(name, value -> Enum.valueOf(type, value));
    }

    public LocalDate requiredDate(String name) {
        return parse(name, requiredString(name), LocalDate::parse);
    }

    public Optional<LocalDate> optionalDate(String name) {
        return optional(name, LocalDate::parse);
    }

    public Instant requiredInstant(String name) {
        return parse(name, requiredString(name), Instant::parse);
    }

    public Optional<Instant> optionalInstant(String name) {
        return optional(name, Instant::parse);
    }

    public Instant requiredLocalTimestamp(String name, ZoneId zone) {
        return parse(name, requiredString(name), value -> localInstant(value, zone));
    }

    public Optional<Instant> optionalLocalTimestamp(String name, ZoneId zone) {
        return optional(name, value -> localInstant(value, zone));
    }

    public List<String> repeatedStrings(String name) {
        String[] values = parameterValues(request, name);
        return values == null ? List.of() : Arrays.stream(values).map(value -> nonBlank(name, value)).toList();
    }

    public <T> List<T> repeatedIds(String name, LongFunction<T> factory) {
        return repeatedStrings(name).stream()
                .map(value -> factory.apply(parse(name, value, RequestParameters::positiveLong))).toList();
    }

    private Optional<String> single(String name) {
        String[] values = parameterValues(request, name);
        if (values == null) {
            return Optional.empty();
        }
        if (values.length != 1) {
            throw invalid(name);
        }
        return Optional.of(values[0]);
    }

    /** Reads raw values for boundary checks such as CSRF, before interpreting a field's contents. */
    public static String[] parameterValues(HttpServletRequest request, String name) {
        try {
            return request.getParameterValues(name);
        } catch (IllegalStateException failure) {
            throw new RequestException(RequestErrorCode.MALFORMED_REQUEST, "The form or query could not be decoded.");
        }
    }

    private <T> Optional<T> optional(String name, Function<String, T> parser) {
        return optionalString(name).map(value -> parse(name, value, parser));
    }

    private static <T> T parse(String name, String value, Function<String, T> parser) {
        try {
            return parser.apply(value);
        } catch (IllegalArgumentException | DateTimeException failure) {
            throw invalid(name);
        }
    }

    private static String nonBlank(String name, String value) {
        if (value.isBlank()) {
            throw invalid(name);
        }
        return value;
    }

    private static long positiveLong(String value) {
        long id = Long.parseLong(value);
        if (id <= 0) {
            throw new IllegalArgumentException();
        }
        return id;
    }

    private static boolean booleanValue(String value) {
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException();
        };
    }

    private static Instant localInstant(String value, ZoneId zone) {
        LocalDateTime local = LocalDateTime.parse(value);
        var offsets = zone.getRules().getValidOffsets(local);
        if (offsets.size() != 1) {
            throw new DateTimeException("Local time is ambiguous or does not exist in the specified zone.");
        }
        return local.toInstant(offsets.getFirst());
    }

    private static RequestException missing(String name) {
        return new RequestException(RequestErrorCode.MISSING_PARAMETER, "Missing parameter: " + name);
    }

    private static RequestException invalid(String name) {
        return new RequestException(RequestErrorCode.INVALID_PARAMETER, "Invalid parameter: " + name);
    }
}
