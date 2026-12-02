package com.studypal.application.assignment;

import com.studypal.application.access.Actor;
import com.studypal.application.assignment.port.LearningPlanner;
import com.studypal.application.assignment.port.LearningStepSuggestion;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.AssignmentId;

import java.util.List;
import java.util.Objects;

import static com.studypal.application.error.ApplicationErrorCode.EXTERNAL_SERVICE_FAILURE;

public final class LearningPlanningService {
    private static final int MAX_SUGGESTIONS = 5;
    private final TransactionManager transactions;
    private final AssignmentRecords records;
    private final LearningPlanner planner;

    public LearningPlanningService(TransactionManager transactions, AssignmentRecords records, LearningPlanner planner) {
        this.transactions = transactions;
        this.records = records;
        this.planner = planner;
    }

    public List<LearningStepSuggestion> suggest(Actor actor, AssignmentId assignmentId) {
        transactions.requireNoTransaction();
        PlanningInput input = transactions.inTransaction(() -> {
            var access = records.lockOwnProgress(actor, assignmentId);
            records.requireWritableProgress(access);
            return new PlanningInput(access.assignment().getTitle(), access.assignment().getDescription().orElse(null));
        });
        List<LearningStepSuggestion> suggestions = planner.suggest(input.title(), input.description());
        if (suggestions == null || suggestions.isEmpty() || suggestions.size() > MAX_SUGGESTIONS
                || suggestions.stream().anyMatch(Objects::isNull)) {
            throw new ApplicationException(EXTERNAL_SERVICE_FAILURE, "Learning planner returned invalid suggestions.");
        }
        return List.copyOf(suggestions);
    }

    private record PlanningInput(String title, String description) { }
}
