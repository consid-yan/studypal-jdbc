package com.studypal.application.assignment.query;

import com.studypal.domain.id.AssignmentId;

import java.util.Optional;
import java.util.List;

/** Assignment progress views for authorized course staff, including appointed assistants. */
public interface LecturerAssignmentProgressQueries {
    /**
     * Returns the active enrollment roster and formal progress for a published assignment. A student
     * without progress is included as NOT_STARTED. Returns empty for an absent or unpublished assignment.
     */
    Optional<LecturerAssignmentProgressSummary> findByAssignmentId(AssignmentId assignmentId);

    /** Existing progress for inactive enrollments on published work or any enrollment on cancelled work. */
    List<LecturerAssignmentProgressSummary.StudentProgress> findHistory(AssignmentId assignmentId);
}
