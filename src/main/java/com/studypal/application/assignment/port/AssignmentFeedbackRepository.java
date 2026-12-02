package com.studypal.application.assignment.port;

import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.AssignmentFeedbackId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.AssignmentFeedback;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Feedback retains its original author when course staffing changes. */
public interface AssignmentFeedbackRepository {
    /** Inserts feedback with a generated ID and no revision time. */
    AssignmentFeedback insert(AssignmentProgressId progressId, UserId authorId, String content, Instant createdAt);

    Optional<AssignmentFeedback> findById(AssignmentFeedbackId id);

    List<AssignmentFeedback> findByAssignmentProgressId(AssignmentProgressId progressId);

    /** Reads and locks the current feedback in an active transaction until its completion. */
    Optional<AssignmentFeedback> lockById(AssignmentFeedbackId id, LockMode mode);

    /** Persists content and revision time. Parent, author, and creation time are immutable. */
    void update(AssignmentFeedback feedback);

    /** Returns true if the feedback was removed and false if it was absent. */
    boolean deleteById(AssignmentFeedbackId id);
}
