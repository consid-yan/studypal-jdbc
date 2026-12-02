package com.studypal.application.assignment.port;

import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.ImportanceLevel;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AssignmentRepository {
    /** Inserts a draft with a generated assignment ID. The description may be null. */
    Assignment insert(CourseId courseId, UserId creatorId, String title, String description,
                      Instant deadline, ImportanceLevel importance, Instant createdAt);

    Optional<Assignment> findById(AssignmentId id);

    /** Reads and locks the current assignment in an active transaction until its completion. */
    Optional<Assignment> lockById(AssignmentId id, LockMode mode);

    List<Assignment> findByCourseId(CourseId courseId);

    List<Assignment> findPublishedByCourseId(CourseId courseId);

    List<Assignment> findByCreatorId(UserId creatorId);

    /** Persists requirements and lifecycle. Publication and initial progress creation share a transaction. */
    void update(Assignment assignment);

    /** Atomically deletes only a stored draft. Returns false if the assignment is absent or no longer a draft. */
    boolean deleteDraft(AssignmentId id);
}
