package com.studypal.application.assignment.port;

import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.LearningStepId;
import com.studypal.domain.model.assignment.LearningStep;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Private steps owned through AssignmentProgress. Step writes leave formal academic progress unchanged. */
public interface LearningStepRepository {
    /** Inserts a NOT_STARTED step. Description and planned timestamps may be null. */
    LearningStep insert(AssignmentProgressId progressId, String title, String description,
                        Instant plannedStart, Instant plannedEnd);

    Optional<LearningStep> findById(LearningStepId id);

    List<LearningStep> findByAssignmentProgressId(AssignmentProgressId progressId);

    /** Reads and locks the current step in an active transaction until its completion. */
    Optional<LearningStep> lockById(LearningStepId id, LockMode mode);

    /** Persists details, scheduled times, status, completion time, and private notes. */
    void update(LearningStep step);

    /** Returns true if the step was removed and false if it was absent. */
    boolean deleteById(LearningStepId id);
}
