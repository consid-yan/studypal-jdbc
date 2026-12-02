package com.studypal.application.course.query;

/** Counts for a lecturer's courses. A student contributes one enrollment for each course they actively attend. */
public record LecturerCourseStatistics(long courseCount, long activeEnrollmentCount, long publishedAssignmentCount) { }
