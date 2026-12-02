package com.studypal.web.bootstrap;

import com.studypal.application.account.AccountDirectory;
import com.studypal.application.account.AccountService;
import com.studypal.application.account.AuthenticationService;
import com.studypal.application.analytics.AnalyticsService;
import com.studypal.application.assignment.AssignmentFeedbackService;
import com.studypal.application.assignment.AssignmentProgressService;
import com.studypal.application.assignment.AssignmentService;
import com.studypal.application.assignment.LearningPlanningService;
import com.studypal.application.assignment.LearningStepService;
import com.studypal.application.course.CourseMembershipService;
import com.studypal.application.course.CourseService;
import com.studypal.application.major.MajorService;
import jakarta.servlet.ServletContext;

/** The application services available to the Web boundary. */
public record ApplicationComponents(AuthenticationService authentication, AccountService accounts,
                                    MajorService majors, CourseService courses,
                                    CourseMembershipService memberships, AssignmentService assignments,
                                    AssignmentProgressService progress, LearningStepService learningSteps,
                                    AssignmentFeedbackService feedback, LearningPlanningService learningPlanning,
                                    AnalyticsService analytics, AccountDirectory accountDirectory) {
    static final String ATTRIBUTE = ApplicationComponents.class.getName();

    public static ApplicationComponents from(ServletContext context) {
        if (context.getAttribute(ATTRIBUTE) instanceof ApplicationComponents components) {
            return components;
        }
        throw new IllegalStateException("StudyPal application services have not been initialized.");
    }
}
