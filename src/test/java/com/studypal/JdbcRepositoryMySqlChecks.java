package com.studypal;

import com.studypal.application.account.query.AdministrativeDashboardStatistics;
import com.studypal.application.course.query.CourseSummary;
import com.studypal.application.course.query.LecturerCourseStatistics;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentFeedback;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.LearningStep;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.InvitationCode;
import com.studypal.domain.model.course.TeachingAssistantAssignment;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.domain.model.user.lecturer.Lecturer;
import com.studypal.domain.model.user.student.DegreeLevel;
import com.studypal.domain.model.user.student.Major;
import com.studypal.domain.model.user.student.Student;
import com.studypal.domain.model.user.student.StudentNumber;
import com.studypal.domain.model.user.student.YearOfStudy;
import com.studypal.infrastructure.config.DatabaseConfig;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcAdminRepository;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcAdministrativeDashboardQueries;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcLecturerRepository;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcStudentRepository;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcUserAccountRepository;
import com.studypal.infrastructure.persistence.jdbc.assignment.JdbcAssignmentFeedbackRepository;
import com.studypal.infrastructure.persistence.jdbc.assignment.JdbcAssignmentProgressRepository;
import com.studypal.infrastructure.persistence.jdbc.assignment.JdbcAssignmentRepository;
import com.studypal.infrastructure.persistence.jdbc.assignment.JdbcLearningStepRepository;
import com.studypal.infrastructure.persistence.jdbc.assignment.JdbcLecturerAssignmentProgressQueries;
import com.studypal.infrastructure.persistence.jdbc.assignment.JdbcStudentAssignmentQueries;
import com.studypal.infrastructure.persistence.jdbc.course.JdbcCourseQueries;
import com.studypal.infrastructure.persistence.jdbc.course.JdbcCourseRepository;
import com.studypal.infrastructure.persistence.jdbc.course.JdbcEnrollmentRepository;
import com.studypal.infrastructure.persistence.jdbc.course.JdbcTeachingAssistantRepository;
import com.studypal.infrastructure.persistence.jdbc.major.JdbcMajorRepository;
import com.studypal.infrastructure.persistence.jdbc.transaction.JdbcTransactionManager;

import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.JdbcTransactionChecks.expect;

/** Exercises the adapters against a disposable database loaded with schema.sql and demo-data.sql. */
public final class JdbcRepositoryMySqlChecks {
    private static final Instant SUPPLIED_TIME = Instant.parse("2026-12-01T12:34:56.123456789Z");
    private static final Instant STORED_TIME = Instant.parse("2026-12-01T12:34:56.123456Z");
    private static final UserId ADMIN = new UserId(1);
    private static final UserId LECTURER = new UserId(2);
    private static final UserId STUDENT = new UserId(4);
    private static final CourseId COURSE = new CourseId(1);
    private static final AssignmentId ASSIGNMENT = new AssignmentId(1);
    private static final CourseCode COURSE_CODE = new CourseCode("DB201");

    private final JdbcTransactionManager manager = new JdbcTransactionManager(DatabaseConfig.dataSource());
    private final JdbcConnectionProvider jdbc = manager.connectionProvider();
    private final JdbcUserAccountRepository accounts = new JdbcUserAccountRepository(jdbc);
    private final JdbcAdminRepository admins = new JdbcAdminRepository(jdbc);
    private final JdbcLecturerRepository lecturers = new JdbcLecturerRepository(jdbc);
    private final JdbcStudentRepository students = new JdbcStudentRepository(jdbc);
    private final JdbcMajorRepository majors = new JdbcMajorRepository(jdbc);
    private final JdbcCourseRepository courses = new JdbcCourseRepository(jdbc);
    private final JdbcEnrollmentRepository enrollments = new JdbcEnrollmentRepository(jdbc);
    private final JdbcTeachingAssistantRepository assistants = new JdbcTeachingAssistantRepository(jdbc);
    private final JdbcAssignmentRepository assignments = new JdbcAssignmentRepository(jdbc);
    private final JdbcAssignmentProgressRepository progress = new JdbcAssignmentProgressRepository(jdbc);
    private final JdbcLearningStepRepository steps = new JdbcLearningStepRepository(jdbc);
    private final JdbcAssignmentFeedbackRepository feedback = new JdbcAssignmentFeedbackRepository(jdbc);
    private final JdbcCourseQueries courseQueries = new JdbcCourseQueries(jdbc);
    private final JdbcStudentAssignmentQueries studentQueries = new JdbcStudentAssignmentQueries(jdbc);
    private final JdbcLecturerAssignmentProgressQueries rosterQueries = new JdbcLecturerAssignmentProgressQueries(jdbc);
    private final JdbcAdministrativeDashboardQueries adminQueries = new JdbcAdministrativeDashboardQueries(jdbc);

    public static void main(String[] args) {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Pass --isolated-mysql for a disposable demo database");
        JdbcRepositoryMySqlChecks checks = new JdbcRepositoryMySqlChecks();
        checks.demoQueries();
        checks.rollBackAfter(checks::accountsAndProfiles);
        checks.rollBackAfter(checks::courseAndAssignmentWrites);
        checks.failureOutcomes();
        checks.concurrentRevalidation();
        System.out.println("Passed MySQL repository and query checks.");
    }

    private void demoQueries() {
        check(accounts.findActiveAdministratorIds().equals(List.of(ADMIN)), "Only active admin accounts are returned");
        check(accounts.findByUsername(new Username("DEMO.STÚDENT")).orElseThrow().getId().equals(STUDENT),
                "Username lookup must follow the unique key collation");
        check(accounts.existsByEmail(new EmailAddress("CÁSEY@studypal.test")), "Email lookup must follow unique collation");
        check(courses.findByCode(COURSE_CODE).size() == 3, "Code lookup returns all matching course instances");
        check(courses.findByInvitationCode(new InvitationCode(" DbLab-2026 ")).orElseThrow().equals(COURSE)
                        && courses.existsByInvitationCode(new InvitationCode("dblab-2026"))
                        && !courses.existsByInvitationCode(new InvitationCode("DBLAB-2026")),
                "Invitation lookup must normalize padding and preserve case");
        check(courseQueries.findByCode(COURSE_CODE).stream().map(CourseSummary::activeEnrollmentCount).toList()
                        .equals(List.of(4L, 1L, 2L)),
                "Course counts should include active pairs with the correct instance");
        check(courseQueries.findAll().size() == 4 && courseQueries.findByLecturerId(LECTURER).size() == 2,
                "Course listings should respect lecturer scope");
        check(courseQueries.findLecturerStatistics(LECTURER).equals(new LecturerCourseStatistics(2, 5, 2)),
                "Lecturer counts should avoid multiplying enrollments and published assignments");
        check(courseQueries.findStudentCourseProgress(STUDENT).stream().map(p -> p.courseId().value()).toList()
                        .equals(List.of(1L, 3L)),
                "Student course history should include the archived course");
        check(studentQueries.findByStudentId(STUDENT).stream().map(s -> s.assignmentId().value()).toList()
                        .equals(List.of(5L, 1L)),
                "Only published work from active enrollments should appear in deadline order");
        var roster = rosterQueries.findByAssignmentId(ASSIGNMENT).orElseThrow();
        check(roster.activeEnrollmentCount() == 4 && roster.completedCount() == 1 && roster.blockedCount() == 1
                        && roster.completionRate() == 0.25 && roster.students().get(2).blockerReason().isPresent(),
                "Staff roster should include only active learners and their formal statuses");
        check(rosterQueries.findByAssignmentId(new AssignmentId(2)).isEmpty(), "Drafts have no staff roster");
        check(adminQueries.getStatistics().equals(new AdministrativeDashboardStatistics(6, 2, 1, 4, 5, 7, 8, 3, 3, 9)),
                "Admin inventory distinguishes status totals from all records");
    }

    private void accountsAndProfiles() {
        Major major = majors.insert("Computer Science");
        check(major.id().value() > 3 && majors.findAll().contains(major), "Major names may repeat");
        majors.update(major);
        majors.update(new Major(major.id(), "New major"));

        UserAccount studentAccount = account("jdbc.student", Role.STUDENT);
        students.insert(new Student(studentAccount.getId(), new StudentNumber(800001), major.id(),
                DegreeLevel.MASTER, new YearOfStudy(1), null));
        var student = students.findByStudentNumber(new StudentNumber(800001)).orElseThrow();
        students.update(new Student(student.id(), new StudentNumber(800002), major.id(), DegreeLevel.DOCTORAL,
                new YearOfStudy(2), "Updated class"));
        check(students.findById(student.id()).orElseThrow().studentNo().equals(student.studentNo())
                        && majors.existsByStudentReference(major.id()),
                "Student profile updates preserve the original business number");

        UserAccount lecturerAccount = account("jdbc.lecturer", Role.LECTURER);
        lecturers.insert(new Lecturer(lecturerAccount.getId(), new EmployeeNumber(800001),
                new Department("Computing"), null, null));
        var lecturer = lecturers.findByEmployeeNumber(new EmployeeNumber(800001)).orElseThrow();
        check(lecturer.title() == null && lecturer.office() == null, "Optional lecturer fields map to null");
        lecturers.update(new Lecturer(lecturer.id(), new EmployeeNumber(800002), lecturer.department(), null, "B21"));
        check(lecturers.findById(lecturer.id()).orElseThrow().employeeNo().equals(lecturer.employeeNo()),
                "Lecturer profile updates preserve the original business number");

        UserAccount adminAccount = account("jdbc.admin", Role.ADMIN);
        admins.insert(new Admin(adminAccount.getId(), new AdminNumber(800001), new Department("Registry"), null));
        var admin = admins.findByAdminNumber(new AdminNumber(800001)).orElseThrow();
        admins.update(new Admin(admin.id(), new AdminNumber(800002), admin.department(), "Administrator"));
        check(admins.findById(admin.id()).orElseThrow().adminNo().equals(admin.adminNo()),
                "Admin profile updates preserve the original business number");
        var locked = accounts.lockById(admin.id(), LockMode.EXCLUSIVE).orElseThrow();
        locked.disable();
        accounts.update(locked);
        check(!accounts.findActiveAdministratorIds().contains(admin.id()) && locked.getCreatedAt().equals(STORED_TIME),
                "Account updates should be visible to reads on the transaction connection");
        check(accounts.findByEmail(locked.getEmail()).orElseThrow().getCreatedAt().equals(STORED_TIME),
                "DATETIME should round-trip at UTC microsecond precision");
        var unused = majors.insert("Unused major");
        check(majors.deleteById(unused.id()) && !majors.deleteById(unused.id()), "Deletion should report existence");
    }

    private void courseAndAssignmentWrites() {
        var semester = courses.findById(COURSE).orElseThrow().getSemester();
        accounts.lockById(LECTURER, LockMode.SHARED).orElseThrow();
        accounts.lockById(STUDENT, LockMode.SHARED).orElseThrow();
        Course course = courses.insert(COURSE_CODE, LECTURER, "JDBC section", semester, null, SUPPLIED_TIME);
        CourseId courseId = course.getId();
        check(courses.lockById(courseId, LockMode.EXCLUSIVE).orElseThrow().getCreatedAt().equals(STORED_TIME),
                "Course writes should bind the UTC creation time");
        course.setInvitationCode(new InvitationCode("Jdbc-2026"), SUPPLIED_TIME);
        courses.update(course);
        check(courses.findById(courseId).orElseThrow().getInvitationExpiresAt().orElseThrow().equals(STORED_TIME),
                "Invitation times should preserve database precision");

        var assistantId = new UserId(8);
        assistants.insert(new TeachingAssistantAssignment(courseId, assistantId, SUPPLIED_TIME));
        check(assistants.findByCourseIdAndAssistantId(courseId, assistantId).orElseThrow().assignedAt().equals(STORED_TIME)
                        && assistants.findByCourseId(courseId).size() == 1
                        && assistants.findByAssistantId(assistantId).size() == 2
                        && assistants.existsByCourseIdAndAssistantId(courseId, assistantId),
                "Assistant lookups should return the appointment");
        check(assistants.deleteById(courseId, assistantId) && !assistants.deleteById(courseId, assistantId),
                "Assistant revocation should remove the pair");

        Assignment draft = assignments.insert(courseId, LECTURER, "Delete this draft", null, SUPPLIED_TIME,
                ImportanceLevel.LOW, SUPPLIED_TIME);
        check(assignments.deleteDraft(draft.getId()) && !assignments.deleteDraft(draft.getId()), "Draft deletion is atomic");
        Assignment published = assignments.insert(courseId, LECTURER, "Useful assignment", null, SUPPLIED_TIME,
                ImportanceLevel.HIGH, SUPPLIED_TIME);
        assignments.lockById(published.getId(), LockMode.EXCLUSIVE).orElseThrow();
        published.publish();
        assignments.update(published);
        check(!assignments.deleteDraft(published.getId())
                        && assignments.findPublishedByCourseId(courseId).getFirst().getId().equals(published.getId()),
                "A published assignment should be protected from draft deletion");
        check(rosterQueries.findByAssignmentId(published.getId()).orElseThrow().activeEnrollmentCount() == 0,
                "A published assignment with no active enrollments should have an empty roster");

        Enrollment enrollment = enrollments.insert(courseId, STUDENT, SUPPLIED_TIME);
        check(rosterQueries.findByAssignmentId(published.getId()).orElseThrow().students().getFirst().progressId().isEmpty()
                        && studentQueries.findByStudentId(STUDENT).stream()
                        .anyMatch(summary -> summary.assignmentId().equals(published.getId())
                                && summary.status() == ProgressStatus.NOT_STARTED),
                "A missing progress row should be represented as pending");
        enrollment.withdraw(SUPPLIED_TIME);
        enrollments.update(enrollment);
        check(!enrollments.existsActiveByCourseIdAndStudentId(courseId, STUDENT), "Withdrawn enrollment should be inactive");
        enrollment.rejoin();
        enrollments.update(enrollment);
        check(enrollments.findByCourseIdAndStudentId(courseId, STUDENT).orElseThrow().id().equals(enrollment.id())
                        && enrollments.findById(enrollment.id()).orElseThrow().enrolledAt().equals(STORED_TIME),
                "Rejoining should preserve enrollment identity and original time");

        AssignmentProgress formal = progress.insert(published.getId(), STUDENT);
        var progressId = formal.getId();
        progress.lockById(progressId, LockMode.EXCLUSIVE).orElseThrow();
        formal.updateNotes("private progress note");
        formal.reportBlocker("reported blocker");
        progress.update(formal);
        LearningStep step = steps.insert(progressId, "private step", null, SUPPLIED_TIME, null);
        steps.lockById(step.getId(), LockMode.EXCLUSIVE).orElseThrow();
        step.complete(SUPPLIED_TIME);
        steps.update(step);
        check(steps.findByAssignmentProgressId(progressId).getFirst().getCompletedAt().orElseThrow().equals(STORED_TIME)
                        && steps.deleteById(step.getId()) && !steps.deleteById(step.getId()),
                "Learning steps should update and delete independently");
        check(progress.findByAssignmentIdAndStudentId(published.getId(), STUDENT).orElseThrow().getStatus()
                        == ProgressStatus.BLOCKED,
                "Step changes should leave formal progress unchanged");
        var staffRows = rosterQueries.findByAssignmentId(published.getId()).orElseThrow().students();
        check(staffRows.getFirst().blockerReason().orElseThrow().equals("reported blocker")
                        && !staffRows.toString().contains("private progress note"),
                "Staff projections should expose reported blockers without private notes");

        AssignmentFeedback comment = feedback.insert(progressId, LECTURER, "feedback", SUPPLIED_TIME);
        feedback.lockById(comment.getId(), LockMode.EXCLUSIVE).orElseThrow();
        comment.reviseContent("edited", SUPPLIED_TIME.plusSeconds(1));
        feedback.update(comment);
        check(feedback.findByAssignmentProgressId(progressId).getFirst().getContent().equals("edited")
                        && feedback.deleteById(comment.getId()) && !feedback.deleteById(comment.getId()),
                "Feedback should round-trip content and support removal");
        course.archive(SUPPLIED_TIME);
        courses.update(course);
        var archived = courses.findById(courseId).orElseThrow();
        check(archived.getStatus() == CourseStatus.ARCHIVED && archived.getInvitationCode().isEmpty()
                        && archived.getInvitationExpiresAt().isEmpty(),
                "Archiving should clear the invitation without excluding active enrollment history");
    }

    private void failureOutcomes() {
        expect(IllegalStateException.class, () -> majors.insert("Outside transaction"));
        expect(IllegalStateException.class, () -> assignments.lockById(ASSIGNMENT, LockMode.SHARED));
        expectCode(ApplicationErrorCode.RESOURCE_NOT_FOUND,
                () -> manager.inTransaction(() -> majors.update(new Major(new MajorId(Long.MAX_VALUE), "Missing major"))));
        expectCode(ApplicationErrorCode.CONFLICT,
                () -> manager.inTransaction(() -> majors.deleteById(new MajorId(1))));

        var majorsBefore = majors.findAll();
        ApplicationException rollbackOnly = expectCode(ApplicationErrorCode.PERSISTENCE_FAILURE,
                () -> manager.inTransaction(() -> {
                    majors.insert("Rolled back with duplicate");
                    ApplicationException duplicate = expectCode(ApplicationErrorCode.DUPLICATE_RESOURCE,
                            () -> account("DEMO.STÚDENT", Role.STUDENT));
                    check(!duplicate.toString().contains("STÚDENT") && duplicate.getCause() == null,
                            "Duplicate diagnostics should omit the rejected value");
                }));
        check(rollbackOnly.getCause() instanceof ApplicationException && majors.findAll().equals(majorsBefore),
                "A caught duplicate exception should roll back earlier writes");

        // Java treats the file separator as blank. The schema's ICU space class does not.
        String blankInDomain = String.valueOf((char) 0x1c);
        ApplicationException invalidCreation = expectCode(ApplicationErrorCode.PERSISTENCE_FAILURE,
                () -> manager.inTransaction(() -> {
                    majors.insert("Rolled back with invalid major");
                    expect(DomainException.class, () -> majors.insert(blankInDomain));
                }));
        check(invalidCreation.getCause() instanceof DomainException && majors.findAll().equals(majorsBefore),
                "A caught Domain error after insertion should roll back the row and earlier writes");

        expectCode(ApplicationErrorCode.PERSISTENCE_FAILURE, () -> manager.inTransaction(() -> {
            majors.insert("Rolled back with invalid plan");
            expect(DomainException.class, () -> steps.insert(new AssignmentProgressId(1), "Collapsed plan", null,
                    STORED_TIME, SUPPLIED_TIME));
        }));
        check(majors.findAll().equals(majorsBefore), "Catching a precision failure should not commit earlier writes");

        rollBackAfter(() -> {
            jdbc.write(statements -> {
                try (PreparedStatement statement = statements.prepareStatement(
                        "INSERT INTO MAJOR (major_id, name) VALUES (-1, 'Invalid imported ID')")) {
                    statement.executeUpdate();
                }
                return null;
            });
            ApplicationException invalid = expectCode(ApplicationErrorCode.PERSISTENCE_FAILURE, majors::findAll);
            check(invalid.getCause() instanceof InfrastructureException infrastructure
                            && infrastructure.code() == InfrastructureErrorCode.DATA_INTEGRITY_FAILURE
                            && infrastructure.getCause() instanceof DomainException,
                    "Invalid stored values should retain a typed mapping failure");
        });

        rollBackAfter(() -> {
            jdbc.write(statements -> {
                try (PreparedStatement mode = statements.prepareStatement("SET SESSION sql_mode = 'STRICT_TRANS_TABLES'")) {
                    mode.executeUpdate();
                }
                try (PreparedStatement statement = statements.prepareStatement("""
                        UPDATE USER_ACCOUNT SET created_at = '0000-00-00 00:00:00' WHERE user_id = ?
                        """)) {
                    statement.setLong(1, STUDENT.value());
                    statement.executeUpdate();
                }
                return null;
            });
            ApplicationException invalid = expectCode(ApplicationErrorCode.PERSISTENCE_FAILURE,
                    () -> accounts.findById(STUDENT));
            check(invalid.getCause() instanceof InfrastructureException infrastructure
                            && infrastructure.code() == InfrastructureErrorCode.DATA_INTEGRITY_FAILURE,
                    "Connector/J failures converting an invalid stored timestamp should be classified as bad data");
        });
    }

    private void concurrentRevalidation() {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            publishAfterRosterChange(worker);
            revalidateLecturerResponsibilities(worker);
            revalidateLastAdministrator(worker);
            revalidateMajorReference(worker);
        } finally {
            worker.shutdownNow();
        }
    }

    private void publishAfterRosterChange(ExecutorService worker) {
        CourseId workshop = new CourseId(4);
        UserId responsibleLecturer = new UserId(3);
        Assignment draft = manager.inTransaction(() -> {
            accounts.lockById(responsibleLecturer, LockMode.SHARED).orElseThrow();
            courses.lockById(workshop, LockMode.SHARED).orElseThrow();
            return assignments.insert(workshop, responsibleLecturer, "Publication race", null, SUPPLIED_TIME,
                    ImportanceLevel.MEDIUM, SUPPLIED_TIME);
        });

        rollBackAfter(() -> {
            check(enrollments.findActiveByCourseId(workshop).isEmpty(), "The workshop starts without learners");
            commitOnOtherSession(worker, () -> {
                accounts.lockById(STUDENT, LockMode.SHARED).orElseThrow();
                courses.lockById(workshop, LockMode.EXCLUSIVE).orElseThrow();
                enrollments.insert(workshop, STUDENT, SUPPLIED_TIME);
            });
            accounts.lockById(responsibleLecturer, LockMode.SHARED).orElseThrow();
            courses.lockById(workshop, LockMode.EXCLUSIVE).orElseThrow();
            check(enrollments.findActiveByCourseId(workshop).getFirst().studentId().equals(STUDENT),
                    "Publication must detect a learner whose account was absent from the original lock plan");
        });

        manager.inTransaction(() -> {
            List<Enrollment> candidates = enrollments.findActiveByCourseId(workshop);
            accounts.lockById(responsibleLecturer, LockMode.SHARED).orElseThrow();
            candidates.forEach(enrollment -> accounts.lockById(enrollment.studentId(), LockMode.SHARED).orElseThrow());
            courses.lockById(workshop, LockMode.EXCLUSIVE).orElseThrow();
            Assignment current = assignments.lockById(draft.getId(), LockMode.EXCLUSIVE).orElseThrow();
            current.publish();
            assignments.update(current);
            for (Enrollment enrollment : enrollments.findActiveByCourseId(workshop)) {
                progress.insert(current.getId(), enrollment.studentId());
            }
        });
        check(progress.findByAssignmentIdAndStudentId(draft.getId(), STUDENT).orElseThrow().getStatus()
                        == ProgressStatus.NOT_STARTED,
                "The retried publication should create progress for the new roster member");
    }

    private void revalidateLecturerResponsibilities(ExecutorService worker) {
        CourseId workshop = new CourseId(4);
        UserId originalLecturer = new UserId(3);
        manager.inTransaction(() -> {
            check(courses.findActiveByLecturerId(originalLecturer).size() == 1,
                    "Discover the active course before reassignment");
            commitOnOtherSession(worker, () -> {
                accounts.lockById(LECTURER, LockMode.SHARED).orElseThrow();
                accounts.lockById(originalLecturer, LockMode.SHARED).orElseThrow();
                Course course = courses.lockById(workshop, LockMode.EXCLUSIVE).orElseThrow();
                course.reassignLecturer(LECTURER);
                courses.update(course);
            });
            accounts.lockById(originalLecturer, LockMode.EXCLUSIVE).orElseThrow();
            check(courses.findActiveByLecturerId(originalLecturer).isEmpty(),
                    "After taking the account lock, a disable operation sees the reassignment");
        });
    }

    private void revalidateLastAdministrator(ExecutorService worker) {
        UserId secondAdmin = manager.inTransaction(() -> {
            UserId id = account("jdbc.concurrent.admin", Role.ADMIN).getId();
            admins.insert(new Admin(id, new AdminNumber(800003), new Department("Registry"), null));
            return id;
        });
        manager.inTransaction(() -> {
            List<UserId> candidates = accounts.findActiveAdministratorIds();
            check(candidates.equals(List.of(ADMIN, secondAdmin)), "Lock candidates should use ascending account IDs");
            commitOnOtherSession(worker, () -> {
                accounts.lockById(ADMIN, LockMode.EXCLUSIVE).orElseThrow();
                UserAccount other = accounts.lockById(secondAdmin, LockMode.EXCLUSIVE).orElseThrow();
                other.disable();
                accounts.update(other);
            });
            candidates.forEach(id -> accounts.lockById(id, LockMode.EXCLUSIVE).orElseThrow());
            check(accounts.findActiveAdministratorIds().equals(List.of(ADMIN)),
                    "Revalidation must show that the candidate administrator can no longer be disabled");
        });
    }

    private void revalidateMajorReference(ExecutorService worker) {
        Major major = manager.inTransaction(() -> majors.insert("Major reference race"));
        expectCode(ApplicationErrorCode.CONFLICT, () -> manager.inTransaction(() -> {
            check(!majors.existsByStudentReference(major.id()), "The major starts without student references");
            commitOnOtherSession(worker, () -> {
                accounts.lockById(STUDENT, LockMode.EXCLUSIVE).orElseThrow();
                Student profile = students.findById(STUDENT).orElseThrow();
                students.update(new Student(STUDENT, profile.studentNo(), major.id(), profile.degreeLevel(),
                        profile.yearOfStudy(), profile.className()));
            });
            majors.deleteById(major.id());
        }));
        check(majors.findById(major.id()).isPresent(), "Concurrent references should prevent major deletion");
    }

    private void commitOnOtherSession(ExecutorService worker, Runnable operation) {
        try {
            worker.submit(() -> manager.inTransaction(operation)).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for the other session", failure);
        } catch (ExecutionException | TimeoutException failure) {
            throw new AssertionError("The concurrent transaction did not commit", failure);
        }
    }

    private UserAccount account(String username, Role role) {
        return accounts.insert(new Username(username), new EmailAddress(username + "@example.test"),
                new PasswordHash("fixture-hash"), "JDBC Fixture", role, SUPPLIED_TIME, null, AccountStatus.ACTIVE);
    }

    private void rollBackAfter(Runnable operation) {
        IllegalStateException abort = new IllegalStateException("Roll back test data");
        check(expect(IllegalStateException.class, () -> manager.inTransaction(() -> {
            operation.run();
            throw abort;
        })) == abort, "Expected fixture rollback");
    }

    private static ApplicationException expectCode(ApplicationErrorCode code, Runnable operation) {
        ApplicationException failure = expect(ApplicationException.class, operation);
        check(failure.code() == code, "Expected " + code + " but got " + failure.code());
        return failure;
    }
}
