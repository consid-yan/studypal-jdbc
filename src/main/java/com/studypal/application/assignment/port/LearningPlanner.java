package com.studypal.application.assignment.port;

import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainException;

import java.util.List;

public interface LearningPlanner {

    /**
     * Returns immutable suggestions for an assignment the student has been authorized to access.
     * The caller finishes its database transaction before invoking this port. Suggestions are
     * transient and require separate student approval before any learning steps are created.
     * @throws DomainException if the supplied assignment content is invalid
     * @throws ApplicationException if planning is unavailable or the provider response is invalid
     */
    List<LearningStepSuggestion> suggest(String assignmentTitle, String assignmentDescription);
}
