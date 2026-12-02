package com.studypal.application.access;

import com.studypal.application.error.ApplicationException;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentFeedback;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.course.TeachingAssistantAssignment;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;
import java.util.Optional;

import static com.studypal.application.error.ApplicationErrorCode.*;

/** Authorization rules over records supplied by the calling transaction. */
public final class AccessPolicy {
    public void requireActive(UserAccount account) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new ApplicationException(ACCOUNT_DISABLED, "The account is disabled.");
        }
    }

    public void requireRole(UserAccount account, Role role) {
        if (account.getRole() != role) {
            throw denied();
        }
    }

    public boolean isResponsibleLecturer(UserAccount account, Course course) {
        return account.getRole() == Role.LECTURER && course.getLecturerId().equals(account.getId());
    }

    public void requireResponsibleLecturer(UserAccount account, Course course) {
        if (!isResponsibleLecturer(account, course)) {
            throw denied();
        }
    }

    public void requireCourseAdministrator(UserAccount account, Course course) {
        if (account.getRole() != Role.ADMIN) {
            requireResponsibleLecturer(account, course);
        }
    }

    public boolean isCourseStaff(UserAccount account, Course course,
                                 Optional<TeachingAssistantAssignment> appointment) {
        return isResponsibleLecturer(account, course) || (account.getRole() == Role.STUDENT
                && appointment.filter(a -> a.courseId().equals(course.getId())
                        && a.assistantId().equals(account.getId())).isPresent());
    }

    public void requireCourseStaff(UserAccount account, Course course,
                                   Optional<TeachingAssistantAssignment> appointment) {
        if (!isCourseStaff(account, course, appointment)) {
            throw denied();
        }
    }

    public boolean canViewCourse(UserAccount account, Course course, Optional<Enrollment> enrollment,
                                 Optional<TeachingAssistantAssignment> appointment) {
        return account.getRole() == Role.ADMIN || isCourseStaff(account, course, appointment)
                || (account.getRole() == Role.STUDENT
                    && enrollment.filter(e -> e.courseId().equals(course.getId())
                            && e.studentId().equals(account.getId())).isPresent());
    }

    public void requireDraftAuthorOrLecturer(UserAccount account, Course course, Assignment assignment,
                                            Optional<TeachingAssistantAssignment> appointment) {
        if (!isResponsibleLecturer(account, course)
                && (!isCourseStaff(account, course, appointment)
                    || !assignment.getCreatorId().equals(account.getId()))) {
            throw denied();
        }
    }

    public boolean canViewAssignment(UserAccount account, Course course, Assignment assignment,
                                     Optional<Enrollment> enrollment, Optional<AssignmentProgress> progress,
                                     Optional<TeachingAssistantAssignment> appointment) {
        if (isResponsibleLecturer(account, course)) {
            return true;
        }
        if (isCourseStaff(account, course, appointment)
                && (assignment.getStatus() == AssignmentStatus.PUBLISHED
                    || assignment.getCreatorId().equals(account.getId()))) {
            return true;
        }
        if (account.getRole() != Role.STUDENT || assignment.getStatus() == AssignmentStatus.DRAFT) {
            return false;
        }
        return progress.filter(p -> p.getStudentId().equals(account.getId())
                        && p.getAssignmentId().equals(assignment.getId())).isPresent()
                || (assignment.getStatus() == AssignmentStatus.PUBLISHED
                    && enrollment.filter(e -> e.studentId().equals(account.getId())
                            && e.courseId().equals(course.getId()) && e.status() == EnrollmentStatus.ACTIVE)
                            .isPresent());
    }

    public void requireProgressOwner(UserAccount account, AssignmentProgress progress) {
        if (account.getRole() != Role.STUDENT || !progress.getStudentId().equals(account.getId())) {
            throw denied();
        }
    }

    /** Step ownership is inherited from its immutable progress reference. */
    public void requirePrivateStepOwner(UserAccount account, AssignmentProgress progress) {
        requireProgressOwner(account, progress);
    }

    public void requireFeedbackAuthor(UserAccount account, AssignmentFeedback feedback) {
        if (!feedback.getAuthorId().equals(account.getId())) {
            throw denied();
        }
    }

    public void requireFeedbackRead(UserAccount account, Course course, Assignment assignment,
                                    AssignmentProgress progress, Optional<Enrollment> targetEnrollment,
                                    Optional<TeachingAssistantAssignment> appointment) {
        if (account.getRole() == Role.STUDENT && progress.getStudentId().equals(account.getId())) {
            requireActive(account);
            return;
        }
        requireTeachingFeedbackRead(account, course, assignment, progress, targetEnrollment, appointment);
    }

    public void requireTeachingFeedbackRead(UserAccount account, Course course, Assignment assignment,
                                            AssignmentProgress progress, Optional<Enrollment> targetEnrollment,
                                            Optional<TeachingAssistantAssignment> appointment) {
        requireActive(account);
        if (isResponsibleLecturer(account, course)) {
            return;
        }
        if (!isCourseStaff(account, course, appointment) || course.getStatus() != CourseStatus.ACTIVE
                || assignment.getStatus() != AssignmentStatus.PUBLISHED
                || targetEnrollment.filter(e -> e.courseId().equals(course.getId())
                    && e.studentId().equals(progress.getStudentId()) && e.status() == EnrollmentStatus.ACTIVE)
                    .isEmpty()) {
            throw denied();
        }
    }

    public void requireActiveEnrollment(Optional<Enrollment> enrollment) {
        if (enrollment.filter(e -> e.status() == EnrollmentStatus.ACTIVE).isEmpty()) {
            throw new ApplicationException(NOT_ENROLLED, "An active course enrollment is required.");
        }
    }

    public void requireActiveCourse(Course course) {
        if (course.getStatus() != CourseStatus.ACTIVE) {
            throw new ApplicationException(COURSE_ARCHIVED, "The course is archived.");
        }
    }

    public void requirePublished(Assignment assignment) {
        if (assignment.getStatus() != AssignmentStatus.PUBLISHED) {
            throw new ApplicationException(CONFLICT, "A published assignment is required.");
        }
    }

    private static ApplicationException denied() {
        return new ApplicationException(ACCESS_DENIED, "Access denied.");
    }
}
