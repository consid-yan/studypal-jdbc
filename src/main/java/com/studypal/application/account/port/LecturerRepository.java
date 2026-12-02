package com.studypal.application.account.port;

import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.domain.model.user.lecturer.Lecturer;

import java.util.Optional;

/** Lecturer profiles share the account's identity. */
public interface LecturerRepository {
    void insert(Lecturer lecturer);

    Optional<Lecturer> findById(UserId id);

    Optional<Lecturer> findByEmployeeNumber(EmployeeNumber employeeNumber);

    /** Persists department, academic title, and office for the existing profile. */
    void update(Lecturer lecturer);
}
