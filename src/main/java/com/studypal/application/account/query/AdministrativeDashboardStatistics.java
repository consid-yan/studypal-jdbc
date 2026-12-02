package com.studypal.application.account.query;

/** System inventory with explicit status breakdowns and enrollment record counts. */
public record AdministrativeDashboardStatistics(
        long studentCount,
        long lecturerCount,
        long administratorCount,
        long courseCount,
        long assignmentCount,
        long activeEnrollmentCount,
        long activeAccountCount,
        long activeCourseCount,
        long publishedAssignmentCount,
        long enrollmentCount
) {
    public long totalAccountCount() {
        return studentCount + lecturerCount + administratorCount;
    }

    public long disabledAccountCount() {
        return totalAccountCount() - activeAccountCount;
    }

    public long archivedCourseCount() {
        return courseCount - activeCourseCount;
    }
}
