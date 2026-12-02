package com.studypal.web.bootstrap;

import com.mysql.cj.jdbc.AbandonedConnectionCleanupThread;
import com.studypal.application.access.AccessPolicy;
import com.studypal.application.account.AccountDirectory;
import com.studypal.application.account.AccountService;
import com.studypal.application.account.AuthenticationService;
import com.studypal.application.analytics.AnalyticsService;
import com.studypal.application.assignment.AssignmentFeedbackService;
import com.studypal.application.assignment.AssignmentProgressInitializer;
import com.studypal.application.assignment.AssignmentProgressService;
import com.studypal.application.assignment.AssignmentRecords;
import com.studypal.application.assignment.AssignmentService;
import com.studypal.application.assignment.LearningPlanningService;
import com.studypal.application.assignment.LearningStepService;
import com.studypal.application.course.CourseMembershipService;
import com.studypal.application.course.CourseRecords;
import com.studypal.application.course.CourseService;
import com.studypal.application.major.MajorService;
import com.studypal.infrastructure.ai.OpenAiCompatibleLearningPlanner;
import com.studypal.infrastructure.config.DatabaseConfig;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcAdminRepository;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcAccountDirectoryQueries;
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
import com.studypal.web.error.ErrorMapper;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

import javax.sql.DataSource;
import java.security.SecureRandom;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Clock;

public final class ApplicationBootstrap implements ServletContextListener {
    @Override
    public void contextInitialized(ServletContextEvent event) {
        var context = event.getServletContext();
        try {
            var cookies = context.getSessionCookieConfig();
            cookies.setSecure(!Boolean.getBoolean("studypal.web.allowLocalHttp"));
            cookies.setAttribute("SameSite", "Lax");
            context.setAttribute(ApplicationComponents.ATTRIBUTE, wire(DatabaseConfig.dataSource()));
        } catch (RuntimeException failure) {
            context.log("StudyPal initialization failed. Verify external database and Web configuration. "
                    + ErrorMapper.diagnostic(failure));
            throw new IllegalStateException("StudyPal application initialization failed.");
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        var context = event.getServletContext();
        context.removeAttribute(ApplicationComponents.ATTRIBUTE);
        ClassLoader loader = context.getClassLoader();
        // A connector installed in the container belongs to the container, not to this WAR.
        if (AbandonedConnectionCleanupThread.class.getClassLoader() == loader) {
            AbandonedConnectionCleanupThread.checkedShutdown();
            for (var driver : DriverManager.drivers().filter(d -> d.getClass().getClassLoader() == loader).toList()) {
                try {
                    DriverManager.deregisterDriver(driver);
                } catch (SQLException failure) {
                    context.log("StudyPal could not deregister its JDBC driver. " + ErrorMapper.diagnostic(failure));
                }
            }
        }
    }

    private static ApplicationComponents wire(DataSource dataSource) {
        var transactions = new JdbcTransactionManager(dataSource);
        var connections = transactions.connectionProvider();
        var accounts = new JdbcUserAccountRepository(connections);
        var students = new JdbcStudentRepository(connections);
        var lecturers = new JdbcLecturerRepository(connections);
        var admins = new JdbcAdminRepository(connections);
        var majors = new JdbcMajorRepository(connections);
        var courses = new JdbcCourseRepository(connections);
        var enrollments = new JdbcEnrollmentRepository(connections);
        var assistants = new JdbcTeachingAssistantRepository(connections);
        var assignments = new JdbcAssignmentRepository(connections);
        var progress = new JdbcAssignmentProgressRepository(connections);
        var steps = new JdbcLearningStepRepository(connections);
        var feedback = new JdbcAssignmentFeedbackRepository(connections);
        var courseQueries = new JdbcCourseQueries(connections);
        var studentAssignments = new JdbcStudentAssignmentQueries(connections);
        var lecturerProgress = new JdbcLecturerAssignmentProgressQueries(connections);
        var dashboard = new JdbcAdministrativeDashboardQueries(connections);

        var clock = Clock.systemUTC();
        var passwords = new Argon2PasswordHasher();
        var planner = new OpenAiCompatibleLearningPlanner();
        var policy = new AccessPolicy();
        var initializer = new AssignmentProgressInitializer(assignments, progress);
        var courseRecords = new CourseRecords(courses, enrollments, assistants);
        var assignmentRecords = new AssignmentRecords(accounts, courseRecords, assignments, progress, policy);

        return new ApplicationComponents(
                new AuthenticationService(transactions, accounts, passwords, policy),
                new AccountService(transactions, accounts, students, lecturers, admins, majors, courses,
                        passwords, policy, clock),
                new MajorService(transactions, accounts, majors, policy),
                new CourseService(transactions, accounts, courses, courseQueries, courseRecords, policy, clock,
                        new SecureRandom()),
                new CourseMembershipService(transactions, accounts, courses, enrollments, assistants,
                        initializer, courseRecords, policy, clock, courseQueries),
                new AssignmentService(transactions, accounts, assignments, progress, enrollments,
                        initializer, assignmentRecords, courseRecords, policy, clock),
                new AssignmentProgressService(transactions, assignmentRecords, progress, policy, clock),
                new LearningStepService(transactions, assignmentRecords, steps, policy, clock),
                new AssignmentFeedbackService(transactions, assignmentRecords, feedback, policy, clock),
                new LearningPlanningService(transactions, assignmentRecords, planner),
                new AnalyticsService(transactions, accounts, assignmentRecords, policy, courseQueries,
                        studentAssignments, lecturerProgress, dashboard, clock),
                new AccountDirectory(transactions, accounts, policy, new JdbcAccountDirectoryQueries(connections)));
    }
}
