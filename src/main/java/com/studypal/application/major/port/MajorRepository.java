package com.studypal.application.major.port;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.model.user.student.Major;

import java.util.List;
import java.util.Optional;

public interface MajorRepository {
    /** Inserts a major with a generated ID. Names may repeat. */
    Major insert(String name);

    Optional<Major> findById(MajorId id);

    List<Major> findAll();

    /** Persists the name of the existing major. */
    void update(Major major);

    /** Checks whether any student profile references this major. */
    boolean existsByStudentReference(MajorId id);

    /**
     * Returns true if removed and false if absent. A student reference prevents deletion and
     * raises {@link ApplicationErrorCode#CONFLICT}, including when established concurrently.
     */
    boolean deleteById(MajorId id);
}
