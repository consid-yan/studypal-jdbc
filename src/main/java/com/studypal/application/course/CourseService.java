package com.studypal.application.course;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.course.port.CourseRepository;
import com.studypal.application.course.query.CourseQueries;
import com.studypal.application.course.query.CourseSummary;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.BusinessRetry;
import com.studypal.application.transaction.LockMode;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.InvitationCode;
import com.studypal.domain.model.course.Semester;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.course.query.CourseWorkspace.*;
import static com.studypal.application.transaction.LockMode.*;
import static com.studypal.application.validation.StorageLimits.*;

public final class CourseService {
    private static final int MAX_INVITATION_ATTEMPTS = 4;
    private final TransactionManager transactions;
    private final CourseRepository courses;
    private final CourseQueries queries;
    private final CourseRecords records;
    private final AccountLocks accounts;
    private final AccessPolicy policy;
    private final Clock clock;
    private final SecureRandom random;

    public CourseService(TransactionManager transactions, UserAccountRepository accounts, CourseRepository courses,
                         CourseQueries queries, CourseRecords records, AccessPolicy policy, Clock clock,
                         SecureRandom random) {
        this.transactions = transactions;
        this.courses = courses;
        this.queries = queries;
        this.records = records;
        this.accounts = new AccountLocks(accounts, policy);
        this.policy = policy;
        this.clock = clock;
        this.random = random;
    }

    public record Details(String name, Semester semester, String description) { }

    public record CourseView(CourseId id, CourseCode code, UserId lecturerId, String name, Semester semester,
                             Optional<String> description, CourseStatus status, Instant createdAt,
                             Optional<Instant> archivedAt) {
        private static CourseView from(Course course) {
            return new CourseView(course.getId(), course.getCode(), course.getLecturerId(), course.getName(),
                    course.getSemester(), course.getDescription(), course.getStatus(), course.getCreatedAt(),
                    course.getArchivedAt());
        }
    }

    public record Invitation(InvitationCode code, Optional<Instant> expiresAt) { }

    public CourseView create(Actor actor, UserId lecturerId, CourseCode code, Details details) {
        return transactions.inTransaction(() -> {
            Map<UserId, UserAccount> locked = accounts.lock(actor, Map.of(lecturerId, SHARED));
            UserAccount acting = locked.get(actor.userId());
            if (acting.getRole() != Role.ADMIN) {
                policy.requireRole(acting, Role.LECTURER);
                if (!acting.getId().equals(lecturerId)) {
                    throw new ApplicationException(ACCESS_DENIED, "Lecturers may create courses for themselves.");
                }
            }
            requireEligibleLecturer(locked.get(lecturerId));
            String name = varchar(nonblank(details.name(), "Course name"), 150, "Course name");
            return CourseView.from(courses.insert(code, lecturerId, name,
                    details.semester(), text(details.description(), "Description"), micros(clock.instant())));
        });
    }

    public CourseView get(Actor actor, CourseId id) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            Course course = records.lock(id, SHARED);
            if (!canView(account, course)) {
                throw CourseRecords.missing();
            }
            return CourseView.from(course);
        });
    }

    public Page<Entry> workspace(Actor actor, String search, CourseStatus status, Participation participation,
                                 CourseId after) {
        return transactions.inTransaction(() -> {
            UserAccount viewer = accounts.actor(actor);
            if (participation != null) {
                policy.requireRole(viewer, Role.STUDENT);
            }
            String keyword = search == null ? null : varchar(search.strip(), 150, "Course search");
            return Page.from(queries.findWorkspace(viewer.getId(), viewer.getRole(), keyword, status, participation,
                    after, PAGE_SIZE + 1), row -> row.course().courseId().value());
        });
    }

    public record WorkspaceCourse(CourseView course, Entry entry, Role viewerRole,
                                  boolean responsible, boolean administrator) {
        public boolean canEdit() {
            return course.status() == CourseStatus.ACTIVE && (responsible || administrator);
        }

        public boolean canReadRoster() {
            return responsible || administrator || entry.assistant();
        }
    }

    public WorkspaceCourse workspaceCourse(Actor actor, CourseId id) {
        return transactions.inTransaction(() -> {
            UserAccount viewer = accounts.actor(actor);
            Course course = records.lock(id, SHARED);
            if (!canView(viewer, course)) {
                throw CourseRecords.missing();
            }
            Entry entry = queries.findWorkspaceCourse(id, viewer.getId(), viewer.getRole())
                    .orElseThrow(CourseRecords::missing);
            return new WorkspaceCourse(CourseView.from(course), entry, viewer.getRole(),
                    policy.isResponsibleLecturer(viewer, course), viewer.getRole() == Role.ADMIN);
        });
    }

    public List<CourseSummary> list(Actor actor) {
        return listVisible(actor, queries::findAll);
    }

    public List<CourseSummary> findByCode(Actor actor, CourseCode code) {
        return listVisible(actor, () -> queries.findByCode(code));
    }

    private List<CourseSummary> listVisible(Actor actor, Supplier<List<CourseSummary>> query) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            List<CourseSummary> candidates = query.get();
            if (account.getRole() == Role.ADMIN) {
                return List.copyOf(candidates);
            }
            Set<CourseId> related = account.getRole() == Role.LECTURER
                    ? courses.findByLecturerId(account.getId()).stream().map(Course::getId).collect(Collectors.toSet())
                    : records.studentCourseCandidates(account.getId());
            Set<CourseId> visible = new HashSet<>();
            candidates.stream().map(CourseSummary::courseId).filter(related::contains)
                    .sorted(Comparator.comparingLong(CourseId::value))
                    .forEach(id -> {
                        if (canView(account, records.lock(id, SHARED))) {
                            visible.add(id);
                        }
                    });
            return visible.isEmpty() ? List.of()
                    : query.get().stream().filter(summary -> visible.contains(summary.courseId())).toList();
        });
    }

    private boolean canView(UserAccount account, Course course) {
        if (account.getRole() != Role.STUDENT) {
            return policy.canViewCourse(account, course, Optional.empty(), Optional.empty());
        }
        return policy.canViewCourse(account, course, records.enrollment(course.getId(), account.getId()),
                records.appointment(course.getId(), account.getId()));
    }

    public CourseView update(Actor actor, CourseId id, Details details) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            Course course = records.lock(id, EXCLUSIVE);
            policy.requireCourseAdministrator(account, course);
            policy.requireActiveCourse(course);
            course.rename(varchar(details.name(), 150, "Course name"));
            course.reschedule(details.semester());
            course.updateDescription(text(details.description(), "Description"));
            courses.update(course);
            return CourseView.from(course);
        });
    }

    public CourseView reassignLecturer(Actor actor, CourseId id, UserId replacement) {
        return BusinessRetry.afterDiscovery(transactions, () -> {
            policy.requireRole(accounts.activeSnapshot(actor), Role.ADMIN);
            Course candidate = courses.findById(id).orElseThrow(CourseRecords::missing);
            Map<UserId, LockMode> plan = new HashMap<>();
            plan.put(candidate.getLecturerId(), SHARED);
            plan.put(replacement, SHARED);
            return transactions.inTransaction(() -> {
                Map<UserId, UserAccount> locked = accounts.lock(actor, plan);
                policy.requireRole(locked.get(actor.userId()), Role.ADMIN);
                Course course = records.lock(id, EXCLUSIVE);
                if (!course.getLecturerId().equals(candidate.getLecturerId())) {
                    BusinessRetry.discoveryChanged();
                }
                policy.requireActiveCourse(course);
                requireEligibleLecturer(locked.get(replacement));
                course.reassignLecturer(replacement);
                courses.update(course);
                return CourseView.from(course);
            });
        });
    }

    private void requireEligibleLecturer(UserAccount account) {
        policy.requireActive(account);
        policy.requireRole(account, Role.LECTURER);
    }

    public Optional<Invitation> invitation(Actor actor, CourseId id) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            Course course = records.lock(id, SHARED);
            policy.requireResponsibleLecturer(account, course);
            return course.getInvitationCode().map(code -> new Invitation(code, course.getInvitationExpiresAt()));
        });
    }

    public Invitation generateInvitation(Actor actor, CourseId id, Instant expiration) {
        return issueInvitation(actor, id, expiration, false);
    }

    public Invitation replaceInvitation(Actor actor, CourseId id, Instant expiration) {
        return issueInvitation(actor, id, expiration, true);
    }

    private Invitation issueInvitation(Actor actor, CourseId id, Instant expiration, boolean replace) {
        transactions.requireNoTransaction();
        Instant expiresAt = micros(expiration);
        for (int attempt = 0; attempt < MAX_INVITATION_ATTEMPTS; attempt++) {
            byte[] entropy = new byte[24];
            random.nextBytes(entropy);
            InvitationCode code = new InvitationCode(Base64.getUrlEncoder().withoutPadding().encodeToString(entropy));
            try {
                changeAsLecturer(actor, id, course -> {
                    if (courses.existsByInvitationCode(code)) {
                        throw new ApplicationException(DUPLICATE_RESOURCE, "Invitation code collision.");
                    }
                    if (replace) {
                        course.replaceInvitationCode(code, expiresAt);
                    } else {
                        course.setInvitationCode(code, expiresAt);
                    }
                });
                return new Invitation(code, Optional.ofNullable(expiresAt));
            } catch (ApplicationException collision) {
                if (collision.code() != DUPLICATE_RESOURCE || collision.getSuppressed().length != 0
                        || attempt == MAX_INVITATION_ATTEMPTS - 1) {
                    throw collision;
                }
            }
        }
        throw new IllegalStateException("Invitation attempts exhausted.");
    }

    public void revokeInvitation(Actor actor, CourseId id) {
        changeAsLecturer(actor, id, Course::revokeInvitationCode);
    }

    public void archive(Actor actor, CourseId id) {
        changeAsLecturer(actor, id, course -> course.archive(micros(clock.instant())));
    }

    private void changeAsLecturer(Actor actor, CourseId id, Consumer<Course> change) {
        transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            Course course = records.lock(id, EXCLUSIVE);
            policy.requireResponsibleLecturer(account, course);
            policy.requireActiveCourse(course);
            change.accept(course);
            courses.update(course);
        });
    }
}
