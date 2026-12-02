package com.studypal.application.account.port;

import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.student.Student;
import com.studypal.domain.model.user.student.StudentNumber;

import java.util.Optional;

/** Student profiles share the account's identity. */
public interface StudentRepository {
    void insert(Student student);

    Optional<Student> findById(UserId id);

    Optional<Student> findByStudentNumber(StudentNumber studentNumber);

    /** Persists major, degree level, year of study, and class name for the existing profile. */
    void update(Student student);
}
