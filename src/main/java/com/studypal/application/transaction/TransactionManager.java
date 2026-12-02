package com.studypal.application.transaction;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Runs synchronous application work within a single database transaction. All repository and query
 * calls made within the operation participate in that transaction. Repository writes and locking
 * reads require an active transaction. Participating adapters never independently commit or roll
 * back. Locks are held until the outermost transaction completes.
 */
public interface TransactionManager {
    /**
     * Rejects an ambient transaction for operations that must release all locks before
     * external work or that may restart discovery from a clean transaction.
     */
    void requireNoTransaction();

    /**
     * Commits the outermost transaction on successful completion and returns the result only
     * after commit. A runtime exception or error escaping the operation triggers rollback and
     * propagates unchanged. Nested calls join the existing transaction and never commit it.
     * An exception or error escaping a nested operation marks the transaction rollback-only.
     * An outer operation that catches that failure still cannot commit the transaction.
     *
     * @throws ApplicationException with {@link ApplicationErrorCode#PERSISTENCE_FAILURE} for a
     *         technical transaction failure or when the outermost operation returns normally but
     *         its transaction must roll back. Preserve the cause when available.
     */
    <T> T inTransaction(Supplier<T> operation);

    /** Runs a transaction operation that returns no value. */
    default void inTransaction(Runnable operation) {
        Objects.requireNonNull(operation, "operation");
        inTransaction(() -> {
            operation.run();
            return null;
        });
    }
}
