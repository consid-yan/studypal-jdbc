package com.studypal.web.error;

import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainException;
import com.studypal.error.StudyPalException;
import com.studypal.infrastructure.error.InfrastructureException;
import jakarta.servlet.ServletException;

import static com.studypal.infrastructure.error.InfrastructureErrorCode.DATABASE_UNAVAILABLE;

public final class ErrorMapper {
    private ErrorMapper() { }

    public static int status(Throwable failure) {
        // Containers may wrap a controller exception in ServletException.
        for (int depth = 0; depth < 8 && failure instanceof ServletException
                && failure.getCause() != null; depth++) {
            failure = failure.getCause();
        }
        return switch (failure) {
            case RequestException request -> switch (request.code()) {
                case MISSING_PARAMETER, INVALID_PARAMETER, MALFORMED_REQUEST -> 400;
                case CSRF_REJECTED, HTTPS_REQUIRED -> 403;
                case ROUTE_NOT_FOUND -> 404;
            };
            case DomainException domain -> switch (domain.code()) {
                case INVALID_ID, INVALID_VALUE, INVALID_TIME_RANGE -> 400;
                case INVALID_STATE_TRANSITION -> 409;
            };
            case ApplicationException application -> switch (application.code()) {
                case INVALID_CREDENTIALS, UNAUTHENTICATED -> 401;
                case ACCESS_DENIED, ACCOUNT_DISABLED, NOT_ENROLLED -> 403;
                case RESOURCE_NOT_FOUND -> 404;
                case DUPLICATE_RESOURCE, CONFLICT, COURSE_ARCHIVED, ALREADY_ENROLLED -> 409;
                case PERSISTENCE_FAILURE -> application.getCause() instanceof InfrastructureException cause
                        && cause.code() == DATABASE_UNAVAILABLE
                        ? 503 : 500;
                case PASSWORD_HASHING_FAILURE -> 500;
                case EXTERNAL_SERVICE_FAILURE -> externalStatus(application.getCause());
            };
            case InfrastructureException infrastructure -> switch (infrastructure.code()) {
                case DATABASE_UNAVAILABLE, EXTERNAL_SERVICE_UNAVAILABLE -> 503;
                case INVALID_EXTERNAL_RESPONSE -> 502;
                case EXTERNAL_SERVICE_TIMEOUT -> 504;
                case PERSISTENCE_FAILURE, DATA_INTEGRITY_FAILURE, CONFIGURATION_FAILURE -> 500;
            };
            default -> 500;
        };
    }

    private static int externalStatus(Throwable cause) {
        if (cause instanceof InfrastructureException infrastructure) {
            return switch (infrastructure.code()) {
                case EXTERNAL_SERVICE_UNAVAILABLE -> 503;
                case EXTERNAL_SERVICE_TIMEOUT -> 504;
                default -> 502;
            };
        }
        return 502;
    }

    public static String publicMessage(int status) {
        return switch (status) {
            case 400 -> "The request contains missing or invalid input.";
            case 401 -> "Authentication is required or credentials are invalid.";
            case 403 -> "The request was denied.";
            case 404 -> "The requested resource was not found.";
            case 409 -> "The request conflicts with the current state.";
            case 502, 503, 504 -> "A required service is temporarily unavailable.";
            default -> "An unexpected error occurred.";
        };
    }

    /** Include only code-owned identifiers and stack locations. Exception messages may contain secrets. */
    public static String diagnostic(Throwable failure) {
        StringBuilder output = new StringBuilder();
        for (int depth = 0; failure != null && depth < 4; depth++, failure = failure.getCause()) {
            output.append(depth == 0 ? "" : "\nCaused by ").append(failure.getClass().getName());
            if (failure instanceof StudyPalException typed && typed.code() instanceof Enum<?> code) {
                output.append(" [").append(code.name()).append(']');
            }
            StackTraceElement[] trace = failure.getStackTrace();
            for (int frame = 0; frame < trace.length && frame < 8; frame++) {
                output.append("\n  at ").append(trace[frame]);
            }
        }
        return output.toString();
    }
}
