package com.studypal.application.assignment.query;

import com.studypal.domain.id.UserId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.EnrollmentStatus;

import java.util.List;

/** Student assignment listings. Application verifies access to the student's own results. */
public interface StudentAssignmentQueries {
    /**
     * Returns published assignments in the student's active enrollments, including archived course
     * history. Missing progress is represented as NOT_STARTED. Orders by deadline, then assignment ID.
     */
    List<StudentAssignmentSummary> findByStudentId(UserId studentId);

    /** Non-draft records rooted in the student's own formal progress, including retained history. */
    List<LearningRecord> findLearningRecords(UserId studentId);

    record LearningRecord(StudentAssignmentSummary assignment, AssignmentProgressId progressId,
                          AssignmentStatus assignmentStatus, CourseStatus courseStatus,
                          EnrollmentStatus enrollmentStatus) {
        public boolean current() {
            return assignmentStatus == AssignmentStatus.PUBLISHED && courseStatus == CourseStatus.ACTIVE
                    && enrollmentStatus == EnrollmentStatus.ACTIVE;
        }
    }
}
