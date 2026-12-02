package com.studypal.application.account;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.AdminRepository;
import com.studypal.application.account.port.LecturerRepository;
import com.studypal.application.account.port.PasswordHasher;
import com.studypal.application.account.port.StudentRepository;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.course.port.CourseRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.major.port.MajorRepository;
import com.studypal.application.transaction.BusinessRetry;
import com.studypal.application.transaction.LockMode;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.domain.model.user.lecturer.AcademicTitle;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.domain.model.user.lecturer.Lecturer;
import com.studypal.domain.model.user.student.DegreeLevel;
import com.studypal.domain.model.user.student.Student;
import com.studypal.domain.model.user.student.StudentNumber;
import com.studypal.domain.model.user.student.YearOfStudy;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.transaction.LockMode.*;
import static com.studypal.application.validation.StorageLimits.*;

public final class AccountService {
    private final TransactionManager transactions;
    private final UserAccountRepository accounts;
    private final StudentRepository students;
    private final LecturerRepository lecturers;
    private final AdminRepository admins;
    private final MajorRepository majors;
    private final CourseRepository courses;
    private final PasswordHasher passwords;
    private final AccessPolicy policy;
    private final AccountLocks accountLocks;
    private final Clock clock;

    public AccountService(TransactionManager transactions, UserAccountRepository accounts,
                          StudentRepository students, LecturerRepository lecturers, AdminRepository admins,
                          MajorRepository majors, CourseRepository courses, PasswordHasher passwords,
                          AccessPolicy policy, Clock clock) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.students = students;
        this.lecturers = lecturers;
        this.admins = admins;
        this.majors = majors;
        this.courses = courses;
        this.passwords = passwords;
        this.policy = policy;
        this.accountLocks = new AccountLocks(accounts, policy);
        this.clock = clock;
    }

    public record Details(EmailAddress email, String fullName, PhoneNumber phone) { }

    public record Profile(AccountIdentity identity, EmailAddress email, String fullName,
                          Optional<PhoneNumber> phone, AccountStatus status, Instant createdAt) {
        private static Profile from(UserAccount account) {
            return new Profile(AccountIdentity.from(account), account.getEmail(), account.getFullName(),
                    account.getPhone(), account.getStatus(), account.getCreatedAt());
        }
    }

    public record StudentDetails(StudentNumber number, MajorId major, DegreeLevel degree, YearOfStudy year,
                                 String className) { }

    public record LecturerDetails(EmployeeNumber number, Department department, AcademicTitle title, String office) { }

    public record AdministratorDetails(AdminNumber number, Department department, String position) { }

    public record StudentProfileChanges(MajorId major, DegreeLevel degree, YearOfStudy year, String className) { }

    public record LecturerProfileChanges(Department department, AcademicTitle title, String office) { }

    public record AdministratorProfileChanges(Department department, String position) { }

    public Profile createStudent(Actor actor, Username username, Details details, String password,
                                 StudentDetails profile) {
        return create(actor, username, details, password, Role.STUDENT, id -> {
            Student student = new Student(id, profile.number(), profile.major(), profile.degree(), profile.year(),
                    varchar(profile.className(), 50, "Class name"));
            if (students.findByStudentNumber(student.studentNo()).isPresent()) {
                throw duplicate();
            }
            requireMajor(student.majorId());
            students.insert(student);
        });
    }

    public Profile createLecturer(Actor actor, Username username, Details details, String password,
                                  LecturerDetails profile) {
        return create(actor, username, details, password, Role.LECTURER, id -> {
            Lecturer lecturer = new Lecturer(id, profile.number(), profile.department(), profile.title(),
                    varchar(profile.office(), 100, "Office"));
            if (lecturers.findByEmployeeNumber(lecturer.employeeNo()).isPresent()) {
                throw duplicate();
            }
            varchar(lecturer.department().name(), 100, "Department");
            lecturers.insert(lecturer);
        });
    }

    public Profile createAdministrator(Actor actor, Username username, Details details, String password,
                                       AdministratorDetails profile) {
        return create(actor, username, details, password, Role.ADMIN, id -> {
            Admin admin = new Admin(id, profile.number(), profile.department(),
                    varchar(profile.position(), 50, "Position"));
            if (admins.findByAdminNumber(admin.adminNo()).isPresent()) {
                throw duplicate();
            }
            varchar(admin.department().name(), 100, "Department");
            admins.insert(admin);
        });
    }

    private Profile create(Actor actor, Username username, Details details, String password, Role role,
                           Consumer<UserId> insertProfile) {
        transactions.requireNoTransaction();
        policy.requireRole(accountLocks.activeSnapshot(actor), Role.ADMIN);
        varchar(username.value(), 50, "Username");
        validate(details);
        PasswordHash hash = passwords.hash(password);
        return transactions.inTransaction(() -> {
            policy.requireRole(accountLocks.actor(actor), Role.ADMIN);
            UserAccount account = accounts.insert(username, details.email(), hash, details.fullName(), role,
                    micros(clock.instant()), details.phone(), AccountStatus.ACTIVE);
            insertProfile.accept(account.getId());
            return Profile.from(account);
        });
    }

    public Profile profile(Actor actor) {
        return transactions.inTransaction(() -> Profile.from(accountLocks.actor(actor)));
    }

    public Student studentProfile(Actor actor) {
        return transactions.inTransaction(() -> {
            UserAccount account = accountLocks.actor(actor);
            policy.requireRole(account, Role.STUDENT);
            return students.findById(account.getId()).orElseThrow(() -> missing("Student profile"));
        });
    }

    public Lecturer lecturerProfile(Actor actor) {
        return transactions.inTransaction(() -> {
            UserAccount account = accountLocks.actor(actor);
            policy.requireRole(account, Role.LECTURER);
            return lecturers.findById(account.getId()).orElseThrow(() -> missing("Lecturer profile"));
        });
    }

    public Admin administratorProfile(Actor actor) {
        return transactions.inTransaction(() -> {
            UserAccount account = accountLocks.actor(actor);
            policy.requireRole(account, Role.ADMIN);
            return admins.findById(account.getId()).orElseThrow(() -> missing("Administrator profile"));
        });
    }

    public Profile updateProfile(Actor actor, Details details) {
        UserId id = AccountLocks.identity(actor);
        return transactions.inTransaction(() -> updateDetails(
                accountLocks.lock(actor, Map.of(id, EXCLUSIVE)).get(id), details));
    }

    public Profile updateAccountDetails(Actor administrator, UserId targetId, Details details) {
        return transactions.inTransaction(() -> updateDetails(lockForAdministration(administrator, targetId), details));
    }

    public Profile updateStudentProfile(Actor administrator, UserId targetId, Details details,
                                        StudentProfileChanges changes) {
        return transactions.inTransaction(() -> {
            UserAccount account = lockForAdministration(administrator, targetId);
            policy.requireRole(account, Role.STUDENT);
            Student current = students.findById(targetId).orElseThrow(() -> missing("Student profile"));
            Student updated = new Student(current.id(), current.studentNo(), changes.major(), changes.degree(),
                    changes.year(), varchar(changes.className(), 50, "Class name"));
            requireMajor(updated.majorId());
            Profile profile = updateDetails(account, details);
            students.update(updated);
            return profile;
        });
    }

    public Profile updateLecturerProfile(Actor administrator, UserId targetId, Details details,
                                         LecturerProfileChanges changes) {
        return transactions.inTransaction(() -> {
            UserAccount account = lockForAdministration(administrator, targetId);
            policy.requireRole(account, Role.LECTURER);
            Lecturer current = lecturers.findById(targetId).orElseThrow(() -> missing("Lecturer profile"));
            Lecturer updated = new Lecturer(current.id(), current.employeeNo(), changes.department(), changes.title(),
                    varchar(changes.office(), 100, "Office"));
            varchar(updated.department().name(), 100, "Department");
            Profile profile = updateDetails(account, details);
            lecturers.update(updated);
            return profile;
        });
    }

    public Profile updateAdministratorProfile(Actor administrator, UserId targetId, Details details,
                                              AdministratorProfileChanges changes) {
        return transactions.inTransaction(() -> {
            UserAccount account = lockForAdministration(administrator, targetId);
            policy.requireRole(account, Role.ADMIN);
            Admin current = admins.findById(targetId).orElseThrow(() -> missing("Administrator profile"));
            Admin updated = new Admin(current.id(), current.adminNo(), changes.department(),
                    varchar(changes.position(), 50, "Position"));
            varchar(updated.department().name(), 100, "Department");
            Profile profile = updateDetails(account, details);
            admins.update(updated);
            return profile;
        });
    }

    private UserAccount lockForAdministration(Actor actor, UserId targetId) {
        Map<UserId, UserAccount> locked = accountLocks.lock(actor, Map.of(targetId, EXCLUSIVE));
        policy.requireRole(locked.get(actor.userId()), Role.ADMIN);
        return locked.get(targetId);
    }

    private Profile updateDetails(UserAccount account, Details details) {
        validate(details);
        account.changeEmail(details.email());
        account.rename(details.fullName());
        if (details.phone() == null) {
            account.removePhone();
        } else {
            account.changePhone(details.phone());
        }
        accounts.update(account);
        return Profile.from(account);
    }

    private void requireMajor(MajorId id) {
        if (majors.findById(id).isEmpty()) {
            throw missing("Major");
        }
    }

    public void changePassword(Actor actor, String currentPassword, String newPassword) {
        transactions.requireNoTransaction();
        UserAccount snapshot = accountLocks.activeSnapshot(actor);
        PasswordHash oldHash = snapshot.getPasswordHash();
        if (!passwords.verify(currentPassword, oldHash)) {
            throw new ApplicationException(INVALID_CREDENTIALS, "Invalid current password.");
        }
        PasswordHash newHash = passwords.hash(newPassword);
        transactions.inTransaction(() -> {
            UserId id = snapshot.getId();
            UserAccount account = accountLocks.lock(actor, Map.of(id, EXCLUSIVE)).get(id);
            if (!account.getPasswordHash().equals(oldHash)) {
                throw new ApplicationException(CONFLICT, "Credentials changed during password verification.");
            }
            account.changePassword(newHash);
            accounts.update(account);
        });
    }

    public void disable(Actor actor, UserId targetId) {
        BusinessRetry.afterDiscovery(transactions, () -> {
            policy.requireRole(accountLocks.activeSnapshot(actor), Role.ADMIN);
            UserAccount candidate = accounts.findById(targetId).orElseThrow(() -> missing("Account"));
            Map<UserId, LockMode> plan = new HashMap<>();
            if (candidate.getRole() == Role.ADMIN) {
                accounts.findActiveAdministratorIds().forEach(id -> plan.put(id, EXCLUSIVE));
            }
            plan.put(targetId, EXCLUSIVE);
            transactions.inTransaction(() -> disableLocked(actor, targetId, plan));
            return null;
        });
    }

    private void disableLocked(Actor actor, UserId targetId, Map<UserId, LockMode> plan) {
        Map<UserId, UserAccount> locked = accountLocks.lock(actor, plan);
        policy.requireRole(locked.get(actor.userId()), Role.ADMIN);
        UserAccount target = locked.get(targetId);
        if (target.getRole() == Role.ADMIN) {
            if (targetId.equals(actor.userId())) {
                throw new ApplicationException(ACCESS_DENIED, "Administrators cannot disable their own account.");
            }
            List<UserId> current = accounts.findActiveAdministratorIds();
            if (!locked.keySet().containsAll(current)) {
                BusinessRetry.discoveryChanged();
            }
            if (current.stream().noneMatch(id -> !id.equals(targetId)
                    && locked.get(id).getRole() == Role.ADMIN
                    && locked.get(id).getStatus() == AccountStatus.ACTIVE)) {
                throw new ApplicationException(CONFLICT, "At least one administrator must remain active.");
            }
        } else if (target.getRole() == Role.LECTURER) {
            var activeCourses = courses.findActiveByLecturerId(targetId).stream().map(Course::getId)
                    .sorted(Comparator.comparingLong(CourseId::value)).toList();
            for (var courseId : activeCourses) {
                Course course = courses.lockById(courseId, SHARED).orElseThrow(() -> missing("Course"));
                if (course.getStatus() == CourseStatus.ACTIVE && course.getLecturerId().equals(targetId)) {
                    throw new ApplicationException(CONFLICT, "The lecturer remains responsible for an active course.");
                }
            }
        }
        target.disable();
        accounts.update(target);
    }

    public void enable(Actor actor, UserId targetId) {
        transactions.inTransaction(() -> {
            policy.requireRole(accountLocks.activeSnapshot(actor), Role.ADMIN);
            Map<UserId, UserAccount> locked = accountLocks.lock(actor, Map.of(targetId, EXCLUSIVE));
            policy.requireRole(locked.get(actor.userId()), Role.ADMIN);
            UserAccount target = locked.get(targetId);
            target.enable();
            accounts.update(target);
        });
    }

    private static void validate(Details details) {
        varchar(details.email().value(), 254, "Email");
        varchar(nonblank(details.fullName(), "Full name"), 100, "Full name");
        if (details.phone() != null) {
            varchar(details.phone().value(), 32, "Phone number");
        }
    }

    private static ApplicationException duplicate() {
        return new ApplicationException(DUPLICATE_RESOURCE, "An account or profile already uses that identifier.");
    }

    private static ApplicationException missing(String resource) {
        return new ApplicationException(RESOURCE_NOT_FOUND, resource + " does not exist.");
    }
}
