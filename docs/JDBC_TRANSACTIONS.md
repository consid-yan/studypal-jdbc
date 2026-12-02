# StudyPal JDBC transactions

Create one `JdbcTransactionManager` with `DatabaseConfig.dataSource()` and pass its `connectionProvider()` to each participating JDBC adapter. The manager acquires and owns one connection for each outermost transaction. Its thread-local context holds that connection and the first cause that marks the transaction rollback-only. The manager removes the context before restoring settings and closing the connection. Keep operations synchronous and on the calling thread.

The JDBC data source reads JVM properties, environment variables, then an explicitly selected external file. The URL and user are required, and the password can be empty. Use the separate user and password settings and a single-server MySQL JDBC URL with a database. The data source uses UTF-8 with the `utf8mb4_general_ci` connection collation, establishes a UTC session, and disables automatic reconnection. For `DATETIME(6)`, adapters convert between UTC `LocalDateTime` and domain `Instant` at the schema's microsecond precision. [Deployment configuration](DEPLOYMENT_CONFIGURATION.md) · [Connector/J time handling](https://dev.mysql.com/doc/connector-j/en/connector-j-time-instants.html)

## Adapter operations

- Use `read` for ordinary reads. The provider borrows and closes a temporary connection when there is no active transaction.
- Use `write` for inserts, updates, and deletes. Use `lockingRead` for row locks, with `LockMode.SHARED` producing `FOR SHARE` and `LockMode.EXCLUSIVE` producing `FOR UPDATE`. Both methods require an active transaction and reuse its connection. Application services acquire locks in the contract order. [Persistence contracts](PERSISTENCE_CONTRACTS.md#transactions-and-locking)
- Close each `PreparedStatement` and `ResultSet` with try-with-resources. Return materialized results from the callback and keep JDBC resources within its scope. The provider offers statement creation without a direct connection handle. The manager owns transaction completion.
- Translate an invalid stored value to `InfrastructureException(DATA_INTEGRITY_FAILURE)` inside the JDBC callback. The provider translates it to `ApplicationException(PERSISTENCE_FAILURE)` and retains the typed cause. Let a failed write escape the JDBC callback so that it marks the transaction rollback-only even if the application catches the exception.

## Failure outcomes

| Event | Behavior |
| --- | --- |
| A callback fails | The outer transaction attempts rollback and propagates the original runtime exception or error. JDBC failures through the provider become `ApplicationException(PERSISTENCE_FAILURE)` with a typed infrastructure cause. |
| A nested callback fails and the outer callback catches it | The nested call joins the transaction and records the first rollback cause. The outer call rolls back and raises `PERSISTENCE_FAILURE` if it would otherwise return successfully. Failed writes and technical JDBC operations also mark the transaction rollback-only. |
| InnoDB chooses the transaction as a deadlock victim | InnoDB rolls back the transaction. A JDBC failure reaching the provider prevents the manager from committing, including when the application catches the reported failure. |
| A lock wait times out | InnoDB typically rolls back just the timed-out statement. The provider marks the whole transaction rollback-only, and the manager attempts to roll it back. |
| Commit throws | The manager reports an uncertain commit outcome and attempts rollback. A successful rollback attempt cannot confirm whether the server already committed. |
| Rollback throws | The manager preserves the primary failure and adds the rollback failure as suppressed. It skips restoring connection settings and still attempts to close the connection. |
| Cleanup fails after commit returns | The manager raises `PERSISTENCE_FAILURE` and explicitly reports that the transaction committed. The cleanup failure is its cause, and additional failures are suppressed. |

Keep JDBC causes and suppressed diagnostics out of user-facing responses. The public error code remains `PERSISTENCE_FAILURE` across technical transaction failures. Inspect the cause and completion context when diagnosing an incident.

There are no automatic retries. Explicit lock ordering reduces deadlocks, and InnoDB can still take additional locks for constraints and scans. A future retry policy belongs at the complete business-transaction boundary. It must account for uncertain commits and for non-idempotent external side effects. [InnoDB error handling](https://dev.mysql.com/doc/refman/8.4/en/innodb-error-handling.html)

## Running the checks with Java 21

Run the standalone JDBC checks with the Maven test classpath described in the [verification commands](WEB_MIGRATION.md#verification-commands).

- `JdbcTransactionChecks` tests transaction state and failure mapping without a database.
- `JdbcMySqlChecks --isolated-mysql` creates and removes a uniquely named InnoDB table. Use an empty database on a disposable MySQL instance and give the test connection permission to create and drop the fixture table.
- `JdbcRepositoryMySqlChecks --isolated-mysql` requires a separate disposable schema initialized from [schema.sql](../sql/schema.sql) and [demo-data.sql](../sql/demo-data.sql). It commits fixture changes to exercise cross-session revalidation.
- The Application concurrency scenarios run from `ApplicationServiceMySqlChecks`. Additional races run in the policy, P03, P04, and bootstrap entry points. Where a check inspects lock waits, grant read access to the relevant `performance_schema` tables in the test environment.
