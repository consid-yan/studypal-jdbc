package com.studypal.application.assignment.port;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.AssignmentProgress;

import java.util.List;
import java.util.Optional;

/** Formal academic progress for each assignment/student pair. */
public interface AssignmentProgressRepository {
    /**
     * Inserts NOT_STARTED progress with a generated ID for a missing assignment/student pair.
     * During publication, enrollment or reinstatement, check for missing pairs under the exclusive
     * course lock before inserting. A duplicate raises {@link ApplicationErrorCode#DUPLICATE_RESOURCE}
     * and existing progress is preserved.
     */
    AssignmentProgress insert(AssignmentId assignmentId, UserId studentId);

    Optional<AssignmentProgress> findById(AssignmentProgressId id);

    Optional<AssignmentProgress> findByAssignmentIdAndStudentId(AssignmentId assignmentId, UserId studentId);

    /** Reads and locks the current progress in an active transaction until its completion. */
    Optional<AssignmentProgress> lockById(AssignmentProgressId id, LockMode mode);

    List<AssignmentProgress> findByAssignmentId(AssignmentId assignmentId);

    List<AssignmentProgress> findByStudentId(UserId studentId);

    /** Persists status, completion time, private notes, and reported blocker reason. */
    void update(AssignmentProgress progress);
}
