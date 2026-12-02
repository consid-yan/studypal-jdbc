package com.studypal.application.course.query;

import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.Semester;

import java.util.Objects;

public record CourseProgress(
        CourseId courseId,
        CourseCode courseCode,
        String courseName,
        Semester semester,
        String lecturerName,
        int totalAssignments,
        int completedAssignments,
        int blockedAssignments
) {
    public CourseProgress {
        Objects.requireNonNull(courseId, "courseId");
        Objects.requireNonNull(courseCode, "courseCode");
        Objects.requireNonNull(courseName, "courseName");
        Objects.requireNonNull(semester, "semester");
        Objects.requireNonNull(lecturerName, "lecturerName");
        if (totalAssignments < 0 || completedAssignments < 0 || blockedAssignments < 0) {
            throw new IllegalArgumentException("Assignment counts must be non-negative");
        }
        if (completedAssignments > totalAssignments - blockedAssignments) {
            throw new IllegalArgumentException("Completed and blocked assignments must fit within the total");
        }
    }

    public double completionRate() {
        return totalAssignments == 0 ? 0.0 : (double) completedAssignments / totalAssignments;
    }
}
