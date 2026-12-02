package com.studypal;

import com.studypal.application.account.AccountDirectory;
import com.studypal.application.account.AccountService;
import com.studypal.application.account.query.AccountDirectoryQueries;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcAccountDirectoryQueries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.application.error.ApplicationErrorCode.*;

public final class AccountDirectoryMySqlChecks {
    public static void main(String[] args) {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        var fixture = new ApplicationMySqlFixture();
        var directory = new AccountDirectory(fixture.transactions, fixture.users, fixture.policy,
                new JdbcAccountDirectoryQueries(fixture.transactions.connectionProvider()));
        fails(UNAUTHENTICATED, () -> directory.accounts(null, null, null, null, null));
        fails(ACCESS_DENIED, () -> directory.accounts(STUDENT, null, null, null, null));
        fails(ACCESS_DENIED, () -> directory.account(LECTURER, STUDENT.userId()));
        fails(ACCESS_DENIED, () -> directory.eligibleLecturers(LECTURER, null));
        fails(ACCOUNT_DISABLED, () -> directory.eligibleLecturers(DISABLED_STUDENT, null));
        fails(RESOURCE_NOT_FOUND, () -> directory.account(ADMIN, new UserId(Long.MAX_VALUE)));
        fails(ACCESS_DENIED, () -> fixture.majorService.listForAdministration(STUDENT));
        check(!fixture.majorService.listForAdministration(ADMIN).isEmpty(), "Administrator can read Major screen");
        var filtered = directory.accounts(ADMIN, Role.STUDENT, AccountStatus.DISABLED, " BLAIR ", null);
        check(filtered.entries().size() == 1 && filtered.entries().getFirst().id().equals(DISABLED_STUDENT.userId()),
                "Role, status and case-insensitive literal search combine");
        check(directory.accounts(ADMIN, null, null, "%' OR 1=1 --", null).entries().isEmpty(),
                "Search treats punctuation and wildcards literally");
        var detail = directory.account(ADMIN, DISABLED_STUDENT.userId());
        check(detail.profile().status() == AccountStatus.DISABLED && detail.student() != null
                && detail.administrator() == null && detail.lecturer() == null, "Disabled target has a typed profile");
        check(!detail.toString().contains("$argon2") && !filtered.toString().contains("$argon2")
                && !detail.toString().toLowerCase().contains("private"), "Projections contain no credentials or notes");
        check(directory.eligibleLecturers(ADMIN, null).entries().stream().map(AccountDirectoryQueries.EligibleLecturer::id).toList()
                .equals(List.of(LECTURER.userId(), SECOND_LECTURER.userId())), "Only active lecturers in ID order");

        for (int i = 1; i <= 53; i++) {
            String key = "directory.fixture." + i;
            fixture.accounts.createLecturer(ADMIN, new Username(key),
                    new AccountService.Details(new EmailAddress(key + "@studypal.test"), "Directory Fixture " + i,
                            null), PASSWORD, new AccountService.LecturerDetails(new EmployeeNumber(97000 + i),
                            DEPARTMENT, null, null));
        }
        var first = directory.accounts(ADMIN, Role.LECTURER, AccountStatus.ACTIVE, "directory.fixture.", null);
        check(first.entries().size() == 50 && first.nextAfter().isPresent(), "Account cursor is bounded to fifty");
        var second = directory.accounts(ADMIN, Role.LECTURER, AccountStatus.ACTIVE, "directory.fixture.",
                first.nextAfter().orElseThrow());
        List<UserId> ids = new ArrayList<>();
        first.entries().forEach(entry -> ids.add(entry.id()));
        second.entries().forEach(entry -> ids.add(entry.id()));
        check(ids.size() == 53 && ids.stream().distinct().count() == 53 && second.nextAfter().isEmpty()
                && ids.equals(ids.stream().sorted(Comparator.comparingLong(UserId::value)).toList()),
                "Keyset pages advance deterministically without overlapping");
        var eligible = directory.eligibleLecturers(ADMIN, null);
        check(eligible.entries().size() == 50 && eligible.nextAfter().isPresent()
                && directory.eligibleLecturers(ADMIN, eligible.nextAfter().orElseThrow()).entries().size() == 5,
                "Eligible lecturer lookup is also bounded");
        fixture.accounts.disable(ADMIN, ids.getLast());
        check(directory.eligibleLecturers(ADMIN, ids.get(51)).entries().isEmpty(),
                "A disabled lecturer disappears from the next lookup");
        System.out.println("AccountDirectoryMySqlChecks passed");
    }
}
