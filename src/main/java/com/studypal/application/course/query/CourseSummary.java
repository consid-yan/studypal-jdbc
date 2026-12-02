package com.studypal.application.course.query;

import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Semester;

/** Course listing details and the number of active course/student enrollment pairs. */
public record CourseSummary(
        CourseId courseId,
        CourseCode courseCode,
        String courseName,
        Semester semester,
        CourseStatus status,
        String lecturerName,
        long activeEnrollmentCount
) { }
