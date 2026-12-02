package com.studypal.web.controller.assignment;

import com.studypal.application.assignment.port.LearningStepSuggestion;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.id.AssignmentProgressId;
import jakarta.servlet.http.HttpSession;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static com.studypal.application.error.ApplicationErrorCode.CONFLICT;

final class SuggestionReview {
    private static final String ATTRIBUTE = SuggestionReview.class.getName();
    static final int WAIT_SECONDS = 10;
    private static final long COOLDOWN = Duration.ofSeconds(WAIT_SECONDS).toNanos();
    private static final long LIFETIME = Duration.ofMinutes(10).toNanos();
    private boolean generating;
    private boolean started;
    private long lastStart;
    private Draft draft;

    record Draft(AssignmentProgressId owner, String token, List<LearningStepSuggestion> suggestions, long expiresAt) { }

    static SuggestionReview session(HttpSession session) {
        synchronized (session) {
            if (session.getAttribute(ATTRIBUTE) instanceof SuggestionReview existing) {
                return existing;
            }
            var state = new SuggestionReview();
            session.setAttribute(ATTRIBUTE, state);
            return state;
        }
    }

    synchronized boolean begin(long now) {
        if (generating || (started && now - lastStart < COOLDOWN)) {
            return false;
        }
        generating = true;
        started = true;
        lastStart = now;
        expire(now);
        return true;
    }

    synchronized void finish() {
        generating = false;
    }

    synchronized void store(AssignmentProgressId owner, List<LearningStepSuggestion> suggestions, long now) {
        draft = new Draft(owner, UUID.randomUUID().toString(), List.copyOf(suggestions), now + LIFETIME);
    }

    synchronized Draft read(AssignmentProgressId owner, long now) {
        expire(now);
        if (draft == null || !draft.owner().equals(owner)) {
            throw unavailable();
        }
        return draft;
    }

    synchronized void consume(AssignmentProgressId owner, String token, long now) {
        if (!read(owner, now).token().equals(token)) {
            throw unavailable();
        }
        draft = null;
    }

    private void expire(long now) {
        if (draft != null && now - draft.expiresAt() >= 0) {
            draft = null;
        }
    }

    private static ApplicationException unavailable() {
        return new ApplicationException(CONFLICT, "The suggestion review is no longer available.");
    }
}
