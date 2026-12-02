# StudyPal business rules

This register records the approved business decisions. The [Application services audit](APPLICATION_SERVICES.md) traces their implementation and verification.

## Original business decisions

### DB-01 — Account lifecycle

Accounts are disabled and re-enabled. Physical account deletion is prohibited.

Disabled accounts cannot authenticate or perform authenticated operations, including operations originating from existing sessions.

Preserve historical records and restrictive foreign-key relationships.

### DB-02 — Account provisioning

Only active administrators may create accounts.

Create the UserAccount and corresponding role-specific profile atomically.

Business identifiers are supplied independently of UserId.

Roles are immutable.

Public self-registration is prohibited.

The initial administrator is provisioned through a bootstrap mechanism.

Passwords use Argon2id.

### DB-03 — Major directory

Major is an independent entity managed by administrators.

Students reference MajorId.

Department remains a textual value object.

Referenced majors cannot be deleted.

### DB-04 — Invitation-based enrollment

Students join specific course instances through valid invitation codes.

CourseId is the unique course identity.

CourseCode may be duplicated.

Invitation codes are case-sensitive, randomly generated, and managed by the responsible lecturer.

Only active courses accept enrollment.

### DB-05 — Historical enrollment preservation

Withdrawal and removal preserve Enrollment, AssignmentProgress, LearningSteps, and associated feedback.

Inactive enrollment records are excluded from applicable current academic statistics.

Reactivation preserves existing enrollment identity and learning history.

### DB-06 — Atomic progress initialization

Publishing an assignment creates missing NOT_STARTED progress records for every active enrollment, including disabled students whose enrollments remain active.

Joining, rejoining, or reinstating a student creates missing progress for all published assignments.

These operations are atomic.

Existing progress is never overwritten or reset.

LearningSteps are never generated automatically.

### DB-07 — Published assignment revisions

Draft assignments may be edited according to teaching permissions.

Published assignments may change title, description, importance, and deadline.

A published deadline may remain unchanged or be extended, but must not be shortened.

Course and creator references are immutable.

Existing student progress must not be reset.

### DB-08 — Assignment deletion and cancellation

Draft assignments may be physically deleted.

Published assignments may only be cancelled.

Cancellation is terminal.

Cancelled assignments retain historical progress, learning steps, and feedback.

Cancelled assignments and their dependent learning records become read-only and are excluded from applicable current progress statistics.

### DB-09 — Course archiving

Course archiving is terminal.

Archiving clears the invitation code and records the archive timestamp.

Archived courses prohibit subsequent course changes, lecturer reassignment, membership changes, assignment mutations, student progress mutations, learning-step mutations, and feedback mutations.

Authorized historical access remains available.

### DB-10 — Private learning-step deletion

Students may physically delete their own completed or incomplete LearningSteps when the account, enrollment, course, and assignment permit mutations.

Deleting a LearningStep does not modify AssignmentProgress.

### DB-11 — Invitation lifecycle

A course may have one current reusable invitation code.

Expiration is optional.

An invitation becomes invalid at its exact expiration instant.

Replacement, revocation, and course archiving invalidate the previous code.

Existing enrollments are unaffected.

### DB-12 — Teaching assistant revocation

Revocation physically deletes only the TeachingAssistantAssignment association.

Previously authored assignments and feedback are preserved.

Revocation removes current teaching permissions.

### DB-13 — Membership exclusivity

A student cannot simultaneously have an active enrollment and a current teaching assistant appointment in the same course.

An active student must withdraw before becoming a teaching assistant.

An assistant must be revoked before joining the course as a student.

Historical enrollment records do not prevent appointment.

Conflicting operations are rejected and existing memberships are preserved.

### DB-14 — Lecturer disablement

A lecturer cannot be disabled while responsible for any active course.

An administrator must first reassign the active courses to active lecturers.

Archived courses retain their historical responsible lecturer.

Reassignment does not change the original authorship of assignments or feedback.

Current teaching authority belongs to the new responsible lecturer.

### DB-15 — Student and assistant disablement

Disabling a student or assistant preserves enrollment and teaching assistant associations.

Active enrollment records remain active and participate in assignment progress initialization.

Re-enablement restores permissions where all other relevant conditions remain valid.

### DB-16 — Administrator equality and continuity

Administrators have equal administrative authority.

An active administrator may create, disable, and re-enable other administrators.

Self-disablement is prohibited.

At least one administrator must remain active.

Enforce this invariant under concurrent administrator operations.

Do not introduce a super-administrator role.

### DB-17 — Teaching assistant assignment permissions

A current teaching assistant may create drafts and edit or delete their own drafts.

The responsible lecturer may manage all drafts in the course.

Only the responsible lecturer may publish, revise published assignments, or cancel assignments.

Revoked assistants lose these permissions even for assignments they originally authored.

### DB-18 — Enrollment state transitions

Enrollment states are ACTIVE, WITHDRAWN, and REMOVED.

Students may voluntarily withdraw.

The responsible lecturer or an administrator may remove an active enrollment.

A withdrawn student may rejoin through a valid invitation.

A removed student may only be reinstated by the responsible lecturer or an administrator.

Invitation codes cannot bypass removal.

Reactivation preserves EnrollmentId and the original enrolledAt, and clears deactivatedAt.

### DB-19 — Overdue completion

Students may complete assignments after their deadlines.

Overdue status is calculated from the deadline and completion state.

Completion exactly at the deadline is on time.

Deadline extensions affect subsequent overdue calculations.

Course and assignment lifecycle restrictions take precedence over completion permissions.

### DB-20 — Independent teaching feedback

Feedback is associated with AssignmentProgress.

It contains an author, content, creation timestamp, and optional revision timestamp.

Students may inspect feedback belonging to their own progress.

Feedback does not modify progress status.

Teaching staff must not access private student notes or LearningSteps.

Chat, grading, and assignment submission fall outside teaching feedback.

### DB-21 — Feedback creation conditions

Authorized current teaching staff may create feedback for any progress state.

Creation requires an active course, published assignment, active target enrollment, and active author account.

Historical feedback is preserved when the relevant resources become read-only.

### DB-22 — Feedback authorship and modification

Only the original author retaining current teaching permissions may revise or physically delete their feedback.

The responsible lecturer cannot delete another author's feedback.

Revision preserves the original author and creation timestamp and updates the revision timestamp.

Revoked assistants and reassigned lecturers lose modification authority.

Historical feedback remains read-only.

### DB-23 — Course and entity concurrency coordination

Use Course-level shared and exclusive coordination locks together with finer-grained entity locks.

Course-wide membership changes, archiving, reassignment, invitation changes, and assignment publication use exclusive Course locks.

Ordinary learning operations use shared Course locks together with appropriate Assignment, AssignmentProgress, LearningStep, or AssignmentFeedback locks.

Determine lock modes before acquisition.

Acquire each lock in its final mode.

Revalidate business conditions after locking.

### DB-24 — Account concurrency coordination

Authenticated mutations hold an appropriate shared lock on the acting account.

Account mutations use exclusive locks on the accounts being changed.

Additional accounts must be locked when their state affects the operation.

Revalidate account status and authority after acquiring locks.

Preserve account-first lock ordering and transactional consistency.

## Additional approved policies

### P01 — Profile editing permissions

| Property | Active account owner | Active administrator acting on a target account |
| --- | --- | --- |
| Full name | Allowed | Allowed |
| Email address | Allowed | Allowed |
| Phone number | Allowed | Allowed |
| Password | Allowed with current-password verification | Denied |
| Major, degree level, year of study, class name | Denied | Allowed for student profiles |
| Department | Denied | Allowed for lecturer and administrator profiles |
| Academic title and office | Denied | Allowed for lecturer profiles |
| Administrator position | Denied | Allowed for administrator profiles |
| Student number, employee number, administrator number | Denied | Denied |
| Username, account role, system identifier, creation timestamp | Denied | Denied |

Apply role-specific changes only to an account whose actual role matches the profile. Validate the student's Major and preserve unique email addresses. Commit account and profile changes in the same transaction. An administrator may change their own password under the same ownership and current-password rules as any other account. Resetting another user's password is prohibited.

### P02 — Historical feedback access

| Feedback context | Owning student | Current responsible lecturer | Current teaching assistant |
| --- | --- | --- | --- |
| Active course, published assignment, active enrollment | Allowed | Allowed | Allowed |
| Withdrawn enrollment | Allowed | Allowed | Denied |
| Removed enrollment | Allowed | Allowed | Denied |
| Cancelled assignment | Allowed | Allowed | Denied |
| Archived course | Allowed | Allowed | Denied |

Every viewer must have an active authenticated account. Students may read feedback linked to their own progress. The responsible lecturer may read feedback in their course. On archive, the retained lecturer remains responsible for historical access while their account is active. A current teaching assistant needs an active course, a published assignment, and an active target enrollment. Apply the most restrictive applicable condition when states overlap. Former lecturers and revoked assistants lose teaching access regardless of authorship. The administrator role grants no individual feedback access.

Historical access is read-only. Current teaching staff may create feedback under DB-21. Only the original author retaining current teaching authority may revise or delete feedback under DB-22. Progress and learning steps are independent of feedback writes. Private notes and learning steps are visible only to their student owner. Coordinate read authorization and feedback retrieval in one transaction so that revocation and reassignment serialize with retrieval.

### P03 — Unified login identifier namespace

A username or email identifies at most one account across the system. Username and email values share the same uniqueness comparison. An account may use one identifier for both fields. Disabled accounts retain their identifier reservations. Authentication accepts one unambiguous identifier and one password.

### P04 — Independent account and enrollment states

An active responsible lecturer or administrator may reinstate a student whose enrollment is `REMOVED` in an active course, including a student whose account is `DISABLED`. A current teaching assistant appointment in the same course prevents reinstatement. Reactivation preserves the original enrollment identity and enrollment time, clears its deactivation time, and initializes missing progress for published assignments in the same transaction. Existing progress, learning steps, and feedback are preserved.

A disabled account remains disabled after reinstatement. The student cannot authenticate, voluntarily join or withdraw, receive a new teaching assistant appointment, or modify personal progress or learning steps. Authorized removal remains available. Active enrollments participate in progress initialization regardless of the student's account status. DB-05, DB-06, DB-13, DB-15, and DB-18 continue to apply.

## Technical conventions

- Acquire explicit locks in this order. UserAccount → Course → Assignment → AssignmentProgress → LearningStep or AssignmentFeedback. Deduplicate lock targets and acquire same-type rows in ascending identifier order with the final mode. A profile write is coordinated by its account lock. Enrollment and appointment changes are coordinated by the Course lock. The Major foreign key coordinates concurrent Major deletion and profile writes.
- JDBC business transactions use READ_COMMITTED. Recheck state after taking the coordination locks. Nested transactions join the current transaction. A failed nested operation or persistence write marks it rollback-only, including when its failure is caught by a caller.
- Persistence generates database identifiers and returns them to the caller. Business identifiers remain independently supplied. Role profiles share their parent account identifier.
- Store timestamps in UTC at the precision supported by the schema. Apply deadlines and invitation expiry at that precision.
- External AI calls run after the database transaction ends. Only explicit student confirmation persists selected suggestions, under the student's current write permissions.

See the [persistence contracts](PERSISTENCE_CONTRACTS.md) and [JDBC transaction conventions](JDBC_TRANSACTIONS.md) for adapter details.
