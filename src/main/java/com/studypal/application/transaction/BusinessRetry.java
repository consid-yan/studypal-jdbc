package com.studypal.application.transaction;

import com.studypal.application.error.ApplicationException;

import java.util.function.Supplier;

import static com.studypal.application.error.ApplicationErrorCode.CONFLICT;
import static com.studypal.application.error.ApplicationErrorCode.PERSISTENCE_FAILURE;

/** Restarts a whole operation when discovery omitted a row that must be locked earlier. */
public final class BusinessRetry {
    private static final int MAX_ATTEMPTS = 4;

    private BusinessRetry() { }

    public static <T> T afterDiscovery(TransactionManager transactions, Supplier<T> attempt) {
        transactions.requireNoTransaction();
        for (int count = 0; count < MAX_ATTEMPTS; count++) {
            try {
                return attempt.get();
            } catch (DiscoveryChanged changed) {
                if (changed.getSuppressed().length != 0) {
                    throw new ApplicationException(PERSISTENCE_FAILURE,
                            "Could not finish rolling back the changed discovery.", changed);
                }
            }
        }
        throw new ApplicationException(CONFLICT, "Related records changed during the operation. Please retry.");
    }

    public static void discoveryChanged() {
        throw new DiscoveryChanged();
    }

    private static final class DiscoveryChanged extends RuntimeException { }
}
