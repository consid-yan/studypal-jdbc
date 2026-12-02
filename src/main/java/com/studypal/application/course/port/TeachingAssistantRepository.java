package com.studypal.application.course.port;

import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.TeachingAssistantAssignment;

import java.util.List;
import java.util.Optional;

/** Appointment and revocation require the application's exclusive lock on the course. */
public interface TeachingAssistantRepository {
    void insert(TeachingAssistantAssignment assignment);

    Optional<TeachingAssistantAssignment> findByCourseIdAndAssistantId(CourseId courseId, UserId assistantId);

    boolean existsByCourseIdAndAssistantId(CourseId courseId, UserId assistantId);

    List<TeachingAssistantAssignment> findByCourseId(CourseId courseId);

    List<TeachingAssistantAssignment> findByAssistantId(UserId assistantId);

    /** Returns true if the appointment was removed and false if it was absent. Historical authorship is retained. */
    boolean deleteById(CourseId courseId, UserId assistantId);
}
