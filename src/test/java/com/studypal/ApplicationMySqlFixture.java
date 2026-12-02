package com.studypal;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.Actor;
import com.studypal.application.account.AccountService;
import com.studypal.application.account.AuthenticationService;
import com.studypal.application.account.port.PasswordHasher;
import com.studypal.application.account.port.StudentRepository;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.analytics.AnalyticsService;
import com.studypal.application.assignment.AssignmentFeedbackService;
import com.studypal.application.assignment.AssignmentProgressInitializer;
import com.studypal.application.assignment.AssignmentProgressService;
import com.studypal.application.assignment.AssignmentRecords;
import com.studypal.application.assignment.AssignmentService;
import com.studypal.application.assignment.LearningPlanningService;
import com.studypal.application.assignment.LearningStepService;
import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.assignment.port.AssignmentRepository;
import com.studypal.application.assignment.port.LearningPlanner;
import com.studypal.application.assignment.port.LearningStepRepository;
import com.studypal.application.course.CourseMembershipService;
import com.studypal.application.course.CourseRecords;
import com.studypal.application.course.CourseService;
import com.studypal.application.course.port.CourseRepository;
import com.studypal.application.course.port.EnrollmentRepository;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.major.MajorService;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.course.AcademicYear;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.Semester;
import com.studypal.domain.model.course.Term;
import com.studypal.domain.model.course.InvitationCode;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.domain.model.user.student.DegreeLevel;
import com.studypal.domain.model.user.student.StudentNumber;
import com.studypal.domain.model.user.student.YearOfStudy;
import com.studypal.infrastructure.config.DatabaseConfig;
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
import com.studypal.infrastructure.security.Argon2PasswordHasher;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.JdbcTransactionChecks.expect;

final class ApplicationMySqlFixture {
    static final Actor ADMIN = actor(1);
    static final Actor LECTURER = actor(2);
    static final Actor SECOND_LECTURER = actor(3);
    static final Actor STUDENT = actor(4);
    static final Actor SECOND_STUDENT = actor(5);
    static final Actor DISABLED_STUDENT = actor(9);
    static final String PASSWORD = "Synthetic application check password";
    static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    static final MajorId MAJOR = new MajorId(1);
    static final CourseCode CODE = new CourseCode("APP501");
    static final Department DEPARTMENT = new Department("Application Checks");
    static final CourseService.Details COURSE_DETAILS =
            new CourseService.Details("Application checks", new Semester(new AcademicYear(2026), Term.AUTUMN), null);
    static final AssignmentService.Requirements DRAFT =
            new AssignmentService.Requirements("Application work", "Assignment text", NOW.minusSeconds(60),
                    ImportanceLevel.MEDIUM);

    final JdbcTransactionManager transactions = new JdbcTransactionManager(DatabaseConfig.dataSource());
    private final JdbcConnectionProvider jdbc =
            transactions.connectionProvider();
    final AccessPolicy policy = new AccessPolicy();
    final UserAccountRepository users = new JdbcUserAccountRepository(jdbc);
    final StudentRepository students = new JdbcStudentRepository(jdbc);
    final JdbcLecturerRepository lecturers = new JdbcLecturerRepository(jdbc);
    final JdbcAdminRepository admins = new JdbcAdminRepository(jdbc);
    final JdbcMajorRepository majors = new JdbcMajorRepository(jdbc);
    final CourseRepository courses = new JdbcCourseRepository(jdbc);
    final EnrollmentRepository enrollments = new JdbcEnrollmentRepository(jdbc);
    final JdbcTeachingAssistantRepository assistants = new JdbcTeachingAssistantRepository(jdbc);
    final AssignmentRepository assignments = new JdbcAssignmentRepository(jdbc);
    final AssignmentProgressRepository progress = new JdbcAssignmentProgressRepository(jdbc);
    final LearningStepRepository steps = new JdbcLearningStepRepository(jdbc);
    final JdbcAssignmentFeedbackRepository feedback = new JdbcAssignmentFeedbackRepository(jdbc);
    final JdbcCourseQueries courseQueries = new JdbcCourseQueries(jdbc);
    final PasswordHasher passwords = new Argon2PasswordHasher();
    final AssignmentProgressInitializer initializer = new AssignmentProgressInitializer(assignments, progress);
    final AssignmentRecords records = assignmentRecords(users, courses, assignments, progress);
    final AccountService accounts = accounts(users, students, courses, passwords);
    final AuthenticationService auth = new AuthenticationService(transactions, users, passwords, policy);
    final MajorService majorService = new MajorService(transactions, users, majors, policy);
    final CourseService courseService = courses(users, courses, new SecureRandom());
    final CourseMembershipService membership = membership(users, courses);
    final AssignmentService assignmentService = assignments(users, courses, assignments, enrollments, initializer);
    final AssignmentProgressService progressService = progress(users, courses, assignments, progress);
    final LearningStepService stepService = steps(steps);
    final AssignmentFeedbackService feedbackService = feedback(users, courses, assignments);
    final AnalyticsService analytics = new AnalyticsService(transactions, users, records, policy, courseQueries,
            new JdbcStudentAssignmentQueries(jdbc), new JdbcLecturerAssignmentProgressQueries(jdbc),
            new JdbcAdministrativeDashboardQueries(jdbc), CLOCK);

    static Actor actor(long id) {
        return new Actor(new UserId(id));
    }

    AccountService accounts(UserAccountRepository userPort, StudentRepository studentPort, CourseRepository coursePort,
                            PasswordHasher hasher) {
        return new AccountService(transactions, userPort, studentPort, lecturers, admins, majors, coursePort,
                hasher, policy, CLOCK);
    }

    CourseService courses(UserAccountRepository userPort, CourseRepository coursePort, SecureRandom random) {
        return new CourseService(transactions, userPort, coursePort, courseQueries,
                new CourseRecords(coursePort, enrollments, assistants), policy, CLOCK, random);
    }

    CourseMembershipService membership(UserAccountRepository userPort, CourseRepository coursePort) {
        return new CourseMembershipService(transactions, userPort, coursePort, enrollments, assistants, initializer,
                new CourseRecords(coursePort, enrollments, assistants), policy, CLOCK, courseQueries);
    }

    AssignmentService assignments(UserAccountRepository userPort, CourseRepository coursePort,
                                  AssignmentRepository assignmentPort, EnrollmentRepository enrollmentPort,
                                  AssignmentProgressInitializer progressInitializer) {
        var courseRecords = new CourseRecords(coursePort, enrollmentPort, assistants);
        var assignmentRecords = new AssignmentRecords(userPort, courseRecords, assignmentPort, progress, policy);
        return new AssignmentService(transactions, userPort, assignmentPort, progress, enrollmentPort,
                progressInitializer, assignmentRecords, courseRecords, policy, CLOCK);
    }

    AssignmentRecords assignmentRecords(UserAccountRepository userPort, CourseRepository coursePort,
                                        AssignmentRepository assignmentPort, AssignmentProgressRepository progressPort) {
        return new AssignmentRecords(userPort, new CourseRecords(coursePort, enrollments, assistants), assignmentPort,
                progressPort, policy);
    }

    AssignmentProgressService progress(UserAccountRepository userPort, CourseRepository coursePort,
                                       AssignmentRepository assignmentPort, AssignmentProgressRepository progressPort) {
        return new AssignmentProgressService(transactions, assignmentRecords(userPort, coursePort, assignmentPort,
                progressPort), progressPort, policy, CLOCK);
    }

    AssignmentFeedbackService feedback(UserAccountRepository userPort, CourseRepository coursePort,
                                       AssignmentRepository assignmentPort) {
        return new AssignmentFeedbackService(transactions, assignmentRecords(userPort, coursePort, assignmentPort,
                progress), feedback, policy, CLOCK);
    }

    LearningStepService steps(LearningStepRepository stepPort) {
        return new LearningStepService(transactions, records, stepPort, policy, CLOCK);
    }

    LearningPlanningService planning(LearningPlanner planner) {
        return new LearningPlanningService(transactions, records, planner);
    }

    CourseId openCourse() {
        return courseService.create(LECTURER, LECTURER.userId(), CODE, COURSE_DETAILS).id();
    }

    InvitationCode invite(CourseId course) {
        return courseService.generateInvitation(LECTURER, course, null).code();
    }

    AssignmentId draft(CourseId course) {
        return assignmentService.createDraft(LECTURER, course, DRAFT).getId();
    }

    AssignmentId publish(CourseId course) {
        AssignmentId assignment = draft(course);
        assignmentService.publish(LECTURER, assignment);
        return assignment;
    }

    AssignmentProgress progressFor(AssignmentId assignment, Actor student) {
        return progress.findByAssignmentIdAndStudentId(assignment, student.userId()).orElseThrow();
    }

    AssignmentProgressId enrollAndPublish(CourseId course) {
        membership.joinCourse(STUDENT, invite(course));
        return progressFor(publish(course), STUDENT).getId();
    }

    Actor createAdmin(String suffix, long number) {
        return accounts.createAdministrator(ADMIN, username(suffix), details(suffix), PASSWORD,
                new AccountService.AdministratorDetails(new AdminNumber(number), DEPARTMENT, null)).identity().actor();
    }

    Actor createLecturer(String suffix, long number) {
        return accounts.createLecturer(ADMIN, username(suffix), details(suffix), PASSWORD,
                new AccountService.LecturerDetails(new EmployeeNumber(number), DEPARTMENT, null, null)).identity().actor();
    }

    static AccountService.StudentDetails student(long number, MajorId major) {
        return new AccountService.StudentDetails(new StudentNumber(number), major, DegreeLevel.UNDERGRADUATE,
                new YearOfStudy(2), null);
    }

    static Username username(String suffix) {
        return new Username("application." + suffix);
    }

    static AccountService.Details details(String suffix) {
        return new AccountService.Details(new EmailAddress(suffix + "@application.test"), "Application " + suffix, null);
    }

    static void fails(ApplicationErrorCode code, Runnable operation) {
        ApplicationException failure = expect(ApplicationException.class, operation);
        check(failure.code() == code, "Expected " + code + ", got " + failure.code());
    }

    static <T> T after(Class<T> type, T repository, String method, Predicate<Object[]> arguments, Runnable after) {
        return intercept(type, repository, method, arguments, () -> { }, after);
    }

    static <T> T before(Class<T> type, T repository, String method, Predicate<Object[]> arguments, Runnable before) {
        return intercept(type, repository, method, arguments, before, () -> { });
    }

    private static <T> T intercept(Class<T> type, T repository, String method, Predicate<Object[]> arguments,
                                    Runnable before, Runnable after) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, called, args) -> {
            boolean matches = called.getName().equals(method) && arguments.test(args);
            if (matches) {
                before.run();
            }
            try {
                Object result = called.invoke(repository, args);
                if (matches) {
                    after.run();
                }
                return result;
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            }
        }));
    }

    static void race(Gate first, Runnable firstOperation, CountDownLatch secondAtLock, Runnable secondOperation) {
        var threads = Executors.newVirtualThreadPerTaskExecutor();
        try {
            Future<?> a = threads.submit(firstOperation);
            await(first.reached);
            Future<?> b = threads.submit(secondOperation);
            if (secondAtLock == null) {
                completed(b);
            } else {
                await(secondAtLock);
            }
            first.release.countDown();
            completed(a);
            completed(b);
        } finally {
            first.release.countDown();
            threads.shutdownNow();
        }
    }

    static void completed(Future<?> result) {
        try {
            result.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException failure) {
            throw new AssertionError("Concurrent operation failed", failure.getCause());
        } catch (TimeoutException timeout) {
            result.cancel(true);
            throw new AssertionError("Concurrent operation did not finish", timeout);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for concurrent operation", interrupted);
        }
    }

    static void await(CountDownLatch latch) {
        try {
            check(latch.await(10, TimeUnit.SECONDS), "Concurrent test timed out");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted during concurrent test", interrupted);
        }
    }

    static final class Gate {
        private final AtomicBoolean first = new AtomicBoolean(true);
        final CountDownLatch reached = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        void pauseOnce() {
            if (first.compareAndSet(true, false)) {
                reached.countDown();
                await(release);
            }
        }
    }
}
