package com.studypal.web.controller.account;

import com.studypal.application.account.AccountService;
import com.studypal.application.account.query.AccountDirectoryQueries.Detail;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.lecturer.AcademicTitle;
import com.studypal.domain.model.user.lecturer.Lecturer;
import com.studypal.domain.model.user.student.DegreeLevel;
import com.studypal.domain.model.user.student.Student;
import com.studypal.domain.model.user.student.YearOfStudy;
import com.studypal.web.request.RequestParameters;
import com.studypal.web.filter.CsrfFilter;
import jakarta.servlet.http.HttpServletRequest;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class AccountForms {
    private AccountForms() { }

    static void validateCreationFields(RequestParameters parameters, Role role) {
        var fields = new HashSet<>(Set.of(CsrfFilter.PARAMETER, "newRole", "username", "password", "fullName",
                "email", "phone"));
        fields.addAll(switch (role) {
            case STUDENT -> Set.of("studentNo", "majorId", "degreeLevel", "yearOfStudy", "className");
            case LECTURER -> Set.of("employeeNo", "department", "title", "office");
            case ADMIN -> Set.of("adminNo", "department", "position");
        });
        parameters.requireOnly(fields);
    }

    static AccountService.Details contact(RequestParameters parameters) {
        return new AccountService.Details(new EmailAddress(parameters.requiredString("email")),
                parameters.requiredString("fullName"), parameters.optionalString("phone").map(PhoneNumber::new)
                .orElse(null));
    }

    static AccountService.StudentProfileChanges student(RequestParameters parameters) {
        return new AccountService.StudentProfileChanges(parameters.requiredId("majorId", MajorId::new),
                parameters.requiredEnum("degreeLevel", DegreeLevel.class),
                new YearOfStudy(parameters.requiredInt("yearOfStudy")), parameters.optionalString("className")
                .orElse(null));
    }

    static AccountService.LecturerProfileChanges lecturer(RequestParameters parameters) {
        return new AccountService.LecturerProfileChanges(new Department(parameters.requiredString("department")),
                parameters.optionalEnum("title", AcademicTitle.class).orElse(null),
                parameters.optionalString("office").orElse(null));
    }

    static AccountService.AdministratorProfileChanges administrator(RequestParameters parameters) {
        return new AccountService.AdministratorProfileChanges(new Department(parameters.requiredString("department")),
                parameters.optionalString("position").orElse(null));
    }

    static void choices(HttpServletRequest request) {
        request.setAttribute("degrees", DegreeLevel.values());
        request.setAttribute("titles", AcademicTitle.values());
    }

    static Map<String, Object> profile(Detail detail) {
        var account = detail.profile();
        Map<String, Object> view = new HashMap<>();
        view.put("id", account.identity().userId().value());
        view.put("username", account.identity().username().value());
        view.put("role", account.identity().role().name());
        view.put("status", account.status().name());
        view.put("createdAt", account.createdAt().toString());
        view.put("fullName", account.fullName());
        view.put("email", account.email().value());
        view.put("phone", account.phone().map(PhoneNumber::value).orElse(""));
        Student student = detail.student();
        Lecturer lecturer = detail.lecturer();
        Admin admin = detail.administrator();
        switch (account.identity().role()) {
            case STUDENT -> {
                view.put("businessNumber", student.studentNo().value());
                view.put("majorId", student.majorId().value());
                view.put("degreeLevel", student.degreeLevel().name());
                view.put("yearOfStudy", student.yearOfStudy().value());
                view.put("className", student.className());
            }
            case LECTURER -> {
                view.put("businessNumber", lecturer.employeeNo().value());
                view.put("department", lecturer.department().name());
                view.put("title", lecturer.title() == null ? "" : lecturer.title().name());
                view.put("office", lecturer.office());
            }
            case ADMIN -> {
                view.put("businessNumber", admin.adminNo().value());
                view.put("department", admin.department().name());
                view.put("position", admin.position());
            }
        }
        return view;
    }
}
