package com.studypal.application.course.query;

import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.Semester;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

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

    /** Summarizes the published assignments for one student. Missing progress counts as pending. */
    public static CourseProgress forStudent(Course course, String lecturerName, UserId studentId,
                                            Collection<Assignment> assignments,
                                            Collection<AssignmentProgress> assignmentProgress) {
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(studentId, "studentId");
        Objects.requireNonNull(assignments, "assignments");
        Objects.requireNonNull(assignmentProgress, "assignmentProgress");

        Set<AssignmentId> publishedIds = assignments.stream()
                .filter(assignment -> course.getId().equals(assignment.getCourseId()))
                .filter(assignment -> assignment.getStatus() == AssignmentStatus.PUBLISHED)
                .map(Assignment::getId)
                .collect(Collectors.toSet());

        Map<AssignmentId, ProgressStatus> studentStatuses = assignmentProgress.stream()
                .filter(progress -> studentId.equals(progress.getStudentId()))
                .filter(progress -> publishedIds.contains(progress.getAssignmentId()))
                .collect(Collectors.toMap(AssignmentProgress::getAssignmentId, AssignmentProgress::getStatus));

        int completed = 0;
        int blocked = 0;
        for (ProgressStatus status : studentStatuses.values()) {
            if (status.isCompleted()) {
                completed++;
            } else if (status.needsAttention()) {
                blocked++;
            }
        }

        return new CourseProgress(course.getId(), course.getCode(), course.getName(), course.getSemester(),
                lecturerName, publishedIds.size(), completed, blocked);
    }

    public int pendingAssignments() {
        return totalAssignments - completedAssignments;
    }

    public double completionRate() {
        return totalAssignments == 0 ? 0.0 : (double) completedAssignments / totalAssignments;
    }
}
