package com.studypal.application.account.query;

import com.studypal.application.account.AccountService.Profile;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.lecturer.Lecturer;
import com.studypal.domain.model.user.student.Student;

import java.util.List;
import java.util.Optional;

/** Read port for account administration. Callers use the authorized Application boundary. */
public interface AccountDirectoryQueries {
    List<Entry> findAccounts(Role role, AccountStatus status, String keyword, UserId after, int limit);

    Optional<Detail> findAccount(UserId id);

    List<EligibleLecturer> findEligibleLecturers(UserId after, int limit);

    record Entry(UserId id, String username, String fullName, String email, String phone,
                 Role role, AccountStatus status) { }

    record Detail(Profile profile, Student student, Lecturer lecturer, Admin administrator) { }

    record EligibleLecturer(UserId id, String fullName, String department) { }
}
