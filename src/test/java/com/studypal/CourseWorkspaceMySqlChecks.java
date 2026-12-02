package com.studypal;

import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.user.account.AccountStatus;

import java.util.ArrayList;
import java.util.List;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.application.course.query.CourseWorkspace.*;
import static com.studypal.application.error.ApplicationErrorCode.*;

public final class CourseWorkspaceMySqlChecks {
    public static void main(String[] args) {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        var f = new ApplicationMySqlFixture();
        var course = new CourseId(1);
        var assistant = actor(8);
        var search = f.courseService.workspace(ADMIN, "db201", null, null, null);
        check(search.entries().stream().map(row -> row.course().courseId().value()).toList()
                .equals(List.of(1L, 2L, 3L)), "Duplicate code search tracks distinct course instances");
        check(f.courseService.workspace(LECTURER, "DB201", CourseStatus.ARCHIVED, null, null).entries().isEmpty(),
                "Former or unrelated lecturer has no access to an archived course");
        check(f.courseService.workspace(STUDENT, null, null, Participation.ENROLLED, null).entries().size() == 2,
                "A student's active enrollment admits archived history");
        var staff = f.courseService.workspace(assistant, null, null, Participation.ASSISTANT, null);
        check(staff.entries().getFirst().enrollment() == EnrollmentStatus.WITHDRAWN
                && staff.entries().getFirst().assistant(), "Historical enrollment and a current appointment are distinct");
        fails(RESOURCE_NOT_FOUND, () -> f.courseService.workspaceCourse(STUDENT, new CourseId(2)));
        var stats = f.courseService.workspaceCourse(LECTURER, course).entry();
        check(stats.published() == 1 && stats.possible() == 4 && stats.completed() == 1,
                "Only published assignments and active enrollments contribute to course progress");
        var totals = f.analytics.studentCourseTotals(STUDENT);
        check(totals.enrolled() == 2 && totals.published() == 2 && totals.completed() == 2,
                "Student totals contain only own published assignment progress");

        var history = f.membership.roster(ADMIN, course, RosterGroup.ENROLLMENTS, EnrollmentStatus.REMOVED, null);
        var removed = history.page().entries().getFirst();
        check(removed.accountStatus() == AccountStatus.DISABLED
                && removed.enrollmentId().equals(new EnrollmentId(6)), "Disabled account and removed enrollment are distinct");
        var active = f.membership.roster(assistant, course, RosterGroup.ENROLLMENTS, null, null);
        check(active.page().entries().size() == 4 && !active.canManage() && !active.canViewHistory()
                && active.page().entries().stream().allMatch(row -> row.accountStatus() == null),
                "Assistant receives only the active roster with no account status");
        fails(ACCESS_DENIED, () -> f.membership.roster(assistant, course, RosterGroup.ENROLLMENTS,
                EnrollmentStatus.REMOVED, null));
        fails(ACCESS_DENIED, () -> f.membership.roster(assistant, course, RosterGroup.ASSISTANTS, null, null));
        fails(ACCESS_DENIED, () -> f.membership.roster(STUDENT, course, RosterGroup.ENROLLMENTS, null, null));
        fails(ACCESS_DENIED, () -> f.membership.assistantCandidates(ADMIN, course, null, null));
        fails(ACCOUNT_DISABLED, () -> f.courseService.workspace(DISABLED_STUDENT, null, null, null, null));
        check(f.membership.assistantCandidates(LECTURER, course, null, null).entries().isEmpty(),
                "Candidate lookup excludes active learners, current assistants, and disabled accounts");
        f.membership.revokeTeachingAssistant(LECTURER, course, assistant.userId());
        fails(ACCESS_DENIED, () -> f.membership.roster(assistant, course, RosterGroup.ENROLLMENTS, null, null));
        check(f.membership.assistantCandidates(LECTURER, course, "drew", null).entries().getFirst().id()
                .equals(assistant.userId()), "Withdrawn students remain eligible after revocation");

        var second = f.courseService.create(LECTURER, LECTURER.userId(), new CourseCode("W03-EXP"), COURSE_DETAILS);
        var assignment = f.assignmentService.createDraft(LECTURER, second.id(), DRAFT).getId();
        f.assignmentService.publish(LECTURER, assignment);
        var expired = f.courseService.generateInvitation(LECTURER, second.id(), NOW);
        fails(RESOURCE_NOT_FOUND, () -> f.membership.joinCourse(STUDENT, expired.code()));
        var valid = f.courseService.replaceInvitation(LECTURER, second.id(), NOW.plusNanos(1_000));
        var joined = f.membership.joinCourse(STUDENT, valid.code());
        check(joined.status() == EnrollmentStatus.ACTIVE, "One stored microsecond before expiration is valid");
        var progress = f.progress.findByAssignmentIdAndStudentId(assignment, STUDENT.userId()).orElseThrow();
        check(progress.getStatus() == ProgressStatus.NOT_STARTED, "Joining initializes missing published progress");
        f.membership.withdrawFromCourse(STUDENT, second.id());
        var rejoined = f.membership.joinCourse(STUDENT, valid.code());
        check(rejoined.id().equals(joined.id()) && rejoined.enrolledAt().equals(joined.enrolledAt())
                && f.progress.findByAssignmentIdAndStudentId(assignment, STUDENT.userId()).orElseThrow().getId()
                .equals(progress.getId()), "Rejoining retains enrollment and progress identities");
        fails(RESOURCE_NOT_FOUND, () -> f.membership.joinCourse(STUDENT, expired.code()));

        var expected = new ArrayList<Long>();
        for (int i = 0; i < 52; i++) {
            expected.add(f.courseService.create(LECTURER, LECTURER.userId(), new CourseCode("W03-PAGE"),
                    COURSE_DETAILS).id().value());
        }
        var first = f.courseService.workspace(LECTURER, "W03-PAGE", null, null, null);
        var remaining = f.courseService.workspace(LECTURER, "W03-PAGE", null, null, new CourseId(first.nextAfter()));
        var ids = new ArrayList<Long>();
        first.entries().forEach(entry -> ids.add(entry.course().courseId().value()));
        remaining.entries().forEach(entry -> ids.add(entry.course().courseId().value()));
        check(first.entries().size() == 50 && remaining.entries().size() == 2 && remaining.nextAfter() == null
                && ids.equals(expected), "Keyset pages are bounded and deterministic");
        System.out.println("CourseWorkspaceMySqlChecks passed");
    }
}
