package com.studypal.application.course.query;

import com.studypal.domain.id.AssignmentId;

import java.time.Instant;
import java.util.List;

/** Current teaching courses and their published work, without individual student data. */
public record LecturerDashboard(List<Course> courses) {
    public LecturerDashboard {
        courses = List.copyOf(courses);
    }

    public record Course(CourseSummary summary, List<PublishedAssignment> assignments) {
        public Course {
            assignments = List.copyOf(assignments);
        }
    }

    public record PublishedAssignment(AssignmentId id, String title, Instant deadline, long completed) { }
}
