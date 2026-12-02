# StudyPal persistence contracts

The [Domain](../src/main/java/com/studypal/domain), [schema](../sql/schema.sql), and [business decisions](BUSINESS_RULES.md) govern these application ports. The links below lead to the Java signatures. Application operations own authorization, lifecycle decisions, and transaction boundaries.

## Repository coverage

| Table and Domain entity | Repository signatures | Identity and write scope |
| --- | --- | --- |
| `USER_ACCOUNT` / `UserAccount` | [UserAccountRepository](../src/main/java/com/studypal/application/account/port/UserAccountRepository.java) | Generated `UserId`. Stores the username and email as supplied. Active-admin discovery returns `UserId` values. Updates write email, password hash, full name, phone, and status. |
| `LOGIN_IDENTIFIER` | `UserAccountRepository.findByLoginIdentifier`, `insert`, `update` | A collated primary key on `identifier` maps each distinct login key to one `UserId`. A restrictive foreign key protects that reference. Account writes maintain reservations in their transaction. |
| `STUDENT` / `Student` | [StudentRepository](../src/main/java/com/studypal/application/account/port/StudentRepository.java) | Account `UserId` and unique `StudentNumber`. Updates write the `MajorId` reference, degree level, year of study, and class name. |
| `LECTURER` / `Lecturer` | [LecturerRepository](../src/main/java/com/studypal/application/account/port/LecturerRepository.java) | Account `UserId` and unique `EmployeeNumber`. Updates write department, title, and office. |
| `ADMIN` / `Admin` | [AdminRepository](../src/main/java/com/studypal/application/account/port/AdminRepository.java) | Account `UserId` and unique `AdminNumber`. Updates write department and position. |
| `MAJOR` / `Major` | [MajorRepository](../src/main/java/com/studypal/application/major/port/MajorRepository.java) | Generated `MajorId`. List and rename majors, check student references, and delete subject to foreign-key restriction. Names may repeat. |
| `COURSE` / `Course` | [CourseRepository](../src/main/java/com/studypal/application/course/port/CourseRepository.java) | Generated `CourseId`. `CourseCode` can match multiple courses. Invitation lookup returns a candidate `CourseId`. Updates cover the responsible lecturer, editable course information, invitation fields, status, and archive time. |
| `ENROLLMENT` / `Enrollment` | [EnrollmentRepository](../src/main/java/com/studypal/application/course/port/EnrollmentRepository.java) | Generated `EnrollmentId` and a unique `CourseId` / student `UserId` pair. Status transitions retain the original row and enrollment time. |
| `TEACHING_ASSISTANT_ASSIGNMENT` / `TeachingAssistantAssignment` | [TeachingAssistantRepository](../src/main/java/com/studypal/application/course/port/TeachingAssistantRepository.java) | Composite `CourseId` / assistant `UserId`. Supports appointment and revocation. Course and assistant lookups return associations. |
| `ASSIGNMENT` / `Assignment` | [AssignmentRepository](../src/main/java/com/studypal/application/assignment/port/AssignmentRepository.java) | Generated `AssignmentId`. Insert creates a draft. Revisions and lifecycle changes preserve the course, creator, and creation time. Atomic `deleteDraft(AssignmentId)` checks the stored status. |
| `ASSIGNMENT_PROGRESS` / `AssignmentProgress` | [AssignmentProgressRepository](../src/main/java/com/studypal/application/assignment/port/AssignmentProgressRepository.java) | Generated `AssignmentProgressId` and a unique `AssignmentId` / student `UserId` pair. Insert initializes `NOT_STARTED`. Updates persist the state, completion time, private notes, and reported blocker. |
| `LEARNING_STEP` / `LearningStep` | [LearningStepRepository](../src/main/java/com/studypal/application/assignment/port/LearningStepRepository.java) | Generated `LearningStepId`. The immutable parent `AssignmentProgressId` resolves ownership. Updating or deleting a step leaves formal progress unchanged. |
| `ASSIGNMENT_FEEDBACK` / `AssignmentFeedback` | [AssignmentFeedbackRepository](../src/main/java/com/studypal/application/assignment/port/AssignmentFeedbackRepository.java) | Generated `AssignmentFeedbackId`. Updates write content and revision time. Parent progress, author, and creation time stay fixed. Staff changes preserve feedback. |

Profile business numbers are lookup keys. The profile update contracts cover the editable details listed above. Account, login identifier and profile creation belong to one transaction, and password hashing and verification belong to the Application authentication workflow. Invitation checks compare the normalized `InvitationCode` using the schema's case-sensitive key.

### Login identifier storage and comparison

`LOGIN_IDENTIFIER.identifier` is a `VARCHAR(254)` primary key using `utf8mb4_general_ci`. `user_id` is an indexed, signed `BIGINT NOT NULL` referencing `USER_ACCOUNT(user_id)` with `ON DELETE RESTRICT` and `ON UPDATE RESTRICT`. A reservation uses one of the account's supplied spellings as its representative. Equivalent spellings use a single row for the same account. MySQL applies the same collation to the original account columns, repository comparisons, identifier ordering, and the shared key. The old per-field unique indexes are redundant and would acquire conflicting keys on the account insert before the shared reservations, while an email edit acquires the shared reservation before changing the account. Removing those redundant indexes avoids that lock-order cycle. Field-specific lookups use the shared key and filter against the corresponding account property.

The collation is case- and accent-insensitive and uses `PAD SPACE`, so trailing ASCII spaces compare equal. Java preserves spelling and rejects malformed Unicode. It performs no trimming, case folding, email-specific transformations, or Unicode normalization. For example, MySQL 8.0.45 equates `é` and `e` under this collation, while `é` and `e` followed by U+0301 compare differently. Existing deployments retain the established collation behavior when they migrate from the preceding schema. JDBC uses UTF-8 with an `utf8mb4` connection collation.

The repository, bootstrap, and fixture import maintain the account-to-reservation mapping. The primary key arbitrates ownership, and the foreign key protects the parent. Direct SQL writers must maintain both tables in one transaction. Existing databases need the [collision preflight and offline backfill](#migrating-an-existing-account-schema) before the new account repository is enabled.

`insert` creates records and `update` changes existing ones, including an update that leaves all values equal. Updates write the fields documented by the respective interface and leave identity and historical creation fields intact. Physical deletion is available only for unreferenced majors, assistant appointments, drafts, individual steps, and individual feedback.

### Generated IDs and validation

The eight `AUTO_INCREMENT` inserts take creation properties and return the fully constructed Domain entity. Use existing Domain value objects and reuse available Domain validation before issuing the insert. Obtain the generated key from that insert and construct the positive typed ID and the entity in the same transaction. The result can be used by later writes in that transaction. It becomes durable only after the outer transaction commits. The other four inserts accept the complete Domain object with its existing identity.

Some creation rules are private to constructors that require the generated ID. Validate those rules when constructing the entity after key retrieval. Mark the transaction rollback-only and propagate any construction or persistence failure, including when the caller catches it. Use a caller-supplied `Instant` for required times and ensure the returned entity reflects the UTC microseconds that the schema stores. Validate time comparisons at storage precision. [JDBC time mappings](JDBC_TRANSACTIONS.md)

### Outcomes and errors

| Outcome | Application contract |
| --- | --- |
| Single lookup or lock target absent | `Optional.empty()` |
| No matching records | Empty list |
| Existence check misses | `false` |
| Conditional delete misses | `false` if absent. For `deleteDraft` this also covers a row that is no longer a draft. |
| Update target absent | `ApplicationException` with `RESOURCE_NOT_FOUND`. An unchanged existing row is a successful update. |
| Known unique key violated | `ApplicationException` with `DUPLICATE_RESOURCE`. Check results are advisory and schema uniqueness is authoritative. |
| Known write conflict | `ApplicationException` with `CONFLICT`, including a student reference that prevents major deletion or an identified concurrent change that invalidates a write precondition. |
| Stored data cannot be mapped to the Domain or read model | `ApplicationException` with `PERSISTENCE_FAILURE`, preserving a cause such as `InfrastructureException(DATA_INTEGRITY_FAILURE)` with the mapping or Domain failure attached. |
| Technical storage or transaction fault | `ApplicationException` with `PERSISTENCE_FAILURE`, preserving the technical cause. |

The existing Application enum shares `PERSISTENCE_FAILURE` between invalid persisted data and technical failures. The typed cause distinguishes the cases for diagnostics. Keep raw storage exceptions behind the port and omit credentials and private field values from diagnostics. Distinguish bad stored data from a `DomainException` raised on supplied creation values. Adapters mark a transaction rollback-only when a write fails or a technical failure makes continued work unsafe.

## Transactions and locking

All writes and `lockById` calls require an active [TransactionManager](../src/main/java/com/studypal/application/transaction/TransactionManager.java) transaction. Calls without one are programming errors and fail immediately. Ordinary queries can run independently and join the same transaction when invoked inside it. The manager owns commit and rollback. The outer call returns its result only after commit. A runtime exception or error escaping either callback overload propagates unchanged and causes rollback. Nesting joins the current transaction. If a nested failure is caught and the outer callback returns normally, the outer call rolls back and raises `PERSISTENCE_FAILURE`, preserving the first rollback cause where available.

The six `lockById` methods require an explicit [LockMode](../src/main/java/com/studypal/application/transaction/LockMode.java). The MySQL mapping is `SHARED` to `FOR SHARE` and `EXCLUSIVE` to `FOR UPDATE`. A locking lookup reads the current row and holds the lock until the outer transaction commits or rolls back. An empty result cannot serve as a coordination lock. Use the exact primary key to acquire explicit row locks.

```text
UserAccount → Course → Assignment → AssignmentProgress → LearningStep / AssignmentFeedback
```

Deduplicate lock targets and take multiple rows of the same type in ascending typed ID value. Determine the strongest required mode for each row before acquisition, including when the actor is also the target. Avoid lock upgrades. Recheck authorization and lifecycle state after obtaining the relevant locks. While coordinating membership, the Course lock covers enrollment and assistant association writes. Profile writes use the owning account lock and never acquire it after touching the profile. Major deletion and concurrent profile references rely on the restrictive foreign key.

Candidate discovery can happen before locks, but post-lock revalidation must use current committed reads that include this transaction's own writes. This applies to membership pairs, the active roster, the active-admin set, a lecturer's course responsibilities, and published assignments used for enrollment backfill. A JDBC implementation can provide statement-level visibility for non-locking reads with `READ COMMITTED`. A transaction-wide snapshot reused after acquiring a coordination lock can miss changes that committed while it was waiting. Read models assembled from several tables should use a coherent statement snapshot or equivalent. [MySQL transaction isolation levels](https://dev.mysql.com/doc/refman/8.4/en/innodb-transaction-isolation-levels.html)

| Operation | Required coordination |
| --- | --- |
| Provision an account or bootstrap | Lock and revalidate the acting administrator, or take the schema's bootstrap advisory lock. Insert the account to obtain its `UserId`, then insert distinct reservations in collation order and write its role profile. All database changes share one transaction. |
| Change account details | Lock the actor and target accounts in ascending `UserId` order with the target exclusive. Compare the proposed email with the locked email and username using MySQL. Reserve a changed email key unless the account already owns it as its username. Update the account, release only the previous email key that differs from its username, and write any changed profile before commit. A spelling-only edit keeps the existing reservation. Disable and enable keep both reservations. |
| Authenticate | Resolve the identifier through its primary key, verify the password outside a transaction, then lock the account shared and revalidate current status, password hash and ownership of the submitted identifier before returning identity. |
| Publish assignment | Discover candidate student IDs. Lock the acting and candidate student accounts before taking the Course exclusive lock. Revalidate lecturer authority, course state, and the active roster. If the current roster includes an account that was not locked, roll back and retry from account discovery. Lock the assignment exclusively, publish, and create only missing progress in student-ID order in the same transaction. |
| Enroll, rejoin, reinstate, withdraw, remove, appoint, or revoke | Lock actor and relevant student accounts first, then take the Course exclusive lock. Revalidate permissions, course state, student role and applicable status, enrollment, and the assistant association. Reinstatement requires a removed enrollment and allows either target-account status. Rejoining and reinstatement update the original enrollment. For new or restored enrollment, visit published assignments in ascending ID order and insert only missing progress. The exclusive Course lock serializes publication with these membership changes. |
| Invitation enrollment or replacement | Resolve invitation enrollment to a candidate `CourseId` without locking by invitation. After the account locks, lock the Course exclusively and check that it remains active, still carries the supplied code, and still has a valid expiration at the operation's current time. Invitation replacement also holds the exclusive Course lock. The unique index arbitrates concurrent attempts to use the same code across courses. |
| Archive course | After account locks, take the Course exclusive lock. Revalidate the responsible lecturer and active state. Archive and clear both invitation fields in one update, preserving related history. |
| Cancel, revise, or delete assignment | Take the Course shared lock and the Assignment exclusive lock after locking accounts. Recheck course state, current permissions, and the assignment's lifecycle. Cancellation is a status change and preserves progress. Draft deletion checks the stored draft state as part of the delete. |
| Reassign lecturer or disable account | Lock the actor and affected accounts first in ascending order. Course creation and reassignment take shared locks on relevant lecturer accounts and verify that the responsible or replacement lecturer is eligible. Reassignment takes an exclusive Course lock and rechecks its lecturer reference. Disablement takes an exclusive lock on the account, then coordinates affected courses in ascending `CourseId` order and rechecks active responsibilities. If current state reveals another required account lock after the account phase, restart the transaction. |
| Protect the last active administrator | Discover active administrator IDs with `findActiveAdministratorIds`. Include the actor and target in the same sorted account lock plan and take exclusive locks on the candidate administrator accounts for operations that can reduce the active set. Re-read the current active IDs after locking. If the current set contains an unlocked account, restart. Apply the reduction only when another locked active administrator will remain. Every path that can reduce the active set uses this protocol. |
| Change formal progress | Hold the actor account, Course, and Assignment with shared locks and the individual AssignmentProgress with an exclusive lock. Recheck ownership, active enrollment, and lifecycle before changing the progress through its Domain methods. |
| Revise or delete a step or feedback | Take shared locks on the account, Course, Assignment, and parent AssignmentProgress, then lock the child exclusively. Recheck current course and assignment state, step ownership or feedback authorship, and current teaching authority for feedback. Enforce the Domain's nondecreasing feedback revision time. Insertion holds the parent locks and uses the available account and parent references. |

The current progress contract supports ordered single-row inserts after pair lookups under the Course lock. This covers publication, enrollment, and reinstatement. Any later batch must preserve unique pairs, keep existing progress intact, write new rows as `NOT_STARTED`, and surface unrelated failures. Schedule foreign-key relationships with account locks first and reuse existing parent locks. InnoDB can acquire implicit locks on profile and parent records and on unique-index entries even when explicit row locks are ordered. [MySQL locks by statement](https://dev.mysql.com/doc/refman/8.4/en/innodb-locks-set.html)

The JDBC implementation must validate these lock protocols under contention, particularly active-admin revalidation, roster retries, and restrictive major deletion. Classify retryable deadlocks and lock timeouts using their retained causes. Roll back and retry the whole transaction only when the operation is safe to replay and the attempt is known to have rolled back. A lock wait timeout can leave earlier statements intact until explicit rollback. A lost commit acknowledgement has an uncertain outcome and requires different handling. [MySQL error handling](https://dev.mysql.com/doc/refman/8.4/en/innodb-error-handling.html)

Reservation inserts and releases can take implicit InnoDB primary-index record, duplicate-check and insert-intention locks. The reservation's foreign key checks the owning account, already locked or inserted by the writer. New reservations use ordinary `INSERT`. A duplicate is translated to `DUPLICATE_RESOURCE` without including the raw key in the diagnostic. The repository marks failures rollback-only. Once a reservation is released, a waiting contender can claim it after commit. The transaction manager rolls back technical failures such as deadlocks and lock wait timeouts.

## Migrating an existing account schema

Use this procedure for the preceding `USER_ACCOUNT` layout with `BIGINT` IDs, the two named unique indexes, Argon2id hashes, and `utf8mb4_general_ci` account fields. Earlier schemas require a separate compatibility review. Take a backup, confirm the database and column collations, and stop all account writers for the full migration. MySQL DDL commits implicitly. Verify each phase before proceeding.

1. Run the read-only cross-field preflight. The existing unique indexes already enforce same-field uniqueness. If the query returns rows, record the affected account IDs and stop. Resolve ownership through an approved account-data decision before running any DDL. The preflight includes disabled accounts.

   ```sql
   SELECT u.user_id AS username_owner, e.user_id AS email_owner
   FROM USER_ACCOUNT u
   JOIN USER_ACCOUNT e ON u.username COLLATE utf8mb4_general_ci = e.email COLLATE utf8mb4_general_ci
   WHERE u.user_id <> e.user_id
   ORDER BY u.user_id, e.user_id;
   ```

2. Apply only the `CREATE TABLE LOGIN_IDENTIFIER` statement from [schema.sql](../sql/schema.sql). Run the following backfill in a transaction and confirm `missing_fields` and `unmatched_reservations` are both zero before `COMMIT`. On an error or mismatch, `ROLLBACK` the backfill and investigate with writers still offline.

   ```sql
   START TRANSACTION;
   INSERT INTO LOGIN_IDENTIFIER (identifier, user_id)
   SELECT username AS identifier, user_id FROM USER_ACCOUNT
   UNION ALL
   SELECT email, user_id FROM USER_ACCOUNT WHERE email <> username
   ORDER BY identifier;

   SELECT COUNT(*) AS missing_fields
   FROM USER_ACCOUNT u
   LEFT JOIN LOGIN_IDENTIFIER n ON n.identifier = u.username AND n.user_id = u.user_id
   LEFT JOIN LOGIN_IDENTIFIER e ON e.identifier = u.email AND e.user_id = u.user_id
   WHERE n.user_id IS NULL OR e.user_id IS NULL;

   SELECT COUNT(*) AS unmatched_reservations
   FROM LOGIN_IDENTIFIER i JOIN USER_ACCOUNT u ON u.user_id = i.user_id
   WHERE i.identifier <> u.username AND i.identifier <> u.email;
   ```

3. After verification and commit, remove only the obsolete per-field unique indexes with `ALTER TABLE USER_ACCOUNT DROP INDEX uq_user_account_username, DROP INDEX uq_user_account_email;`. Deploy the matching repository before resuming writers. This procedure preserves account IDs, usernames, emails, status, and credentials. If cutover is interrupted, keep writers offline and check the table, backfill, and index state before resuming.

`LoginIdentifierMySqlChecks` covers P03 comparisons, collisions, atomic changes, disabled reservations, rollback-only behavior, and races on separate MySQL connections. Its lock-wait assertions read the disposable server's `performance_schema`. `InitialAdministratorMySqlChecks` covers bootstrap reservations and concurrent first-run attempts. `DisabledReinstatementMySqlChecks` covers P04 authorization, course and appointment restrictions, preservation and atomic backfill, and serialization with account disablement.

## Read models

| Query interface | Result and scope |
| --- | --- |
| [CourseQueries](../src/main/java/com/studypal/application/course/query/CourseQueries.java) | Existing `CourseProgress` for a student's courses, `CourseSummary` for course listings and code search, and `LecturerCourseStatistics` for the responsible lecturer's dashboard. Counts use active enrollment pairs. Lecturer assignment totals use published assignments in courses currently assigned to the lecturer. |
| [StudentAssignmentQueries](../src/main/java/com/studypal/application/assignment/query/StudentAssignmentQueries.java) | `StudentAssignmentSummary` for published assignments in a student's active enrollments, ordered by deadline and assignment ID. Missing progress reads as `NOT_STARTED`. Archived course history stays visible to students with active enrollment records. |
| [LecturerAssignmentProgressQueries](../src/main/java/com/studypal/application/assignment/query/LecturerAssignmentProgressQueries.java) | `LecturerAssignmentProgressSummary` for one published assignment and its active roster. The immutable roster contains typed student and progress references, student display and contact details, formal status, and any reported blocker. The completion rate is completed learners divided by active enrollments, or zero for an empty roster. Missing progress reads as `NOT_STARTED` with an empty progress ID. |
| [AdministrativeDashboardQueries](../src/main/java/com/studypal/application/account/query/AdministrativeDashboardQueries.java) | `AdministrativeDashboardStatistics` for accounts by role, all courses, assignment inventory across all states, and active enrollment pairs. The assignment inventory is a count of records. |

Formal progress uses `AssignmentProgress` for published assignments. Private learning steps, private student notes, and password hashes are absent from the projections. Application checks student ownership, staff authority, and administrator access before serving results.

## JDBC verification

The adapters implement transaction participation, rollback-only tracking, generated-key mapping, write-field boundaries, current reads, conditional draft deletion, and typed failure translation. The integration checks cover rollback, locking, concurrency, and query scope against a disposable MySQL database. [JDBC test instructions](JDBC_TRANSACTIONS.md#running-the-checks-with-java-21)
