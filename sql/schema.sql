-- MySQL 8.0.16+. Run once against a new, explicitly selected database.
-- All DATETIME(6) values represent UTC. The application supplies timestamps.
-- The whitespace class in text checks matches Java Character.isWhitespace.

CREATE TABLE USER_ACCOUNT (
    user_id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(50) NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    role VARCHAR(8) NOT NULL,
    status VARCHAR(8) NOT NULL,
    phone VARCHAR(32) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id),
    KEY ix_user_account_role_status (role, status),
    CONSTRAINT ck_user_account_username CHECK (REGEXP_LIKE(username, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_user_account_email CHECK (REGEXP_LIKE(email, '\\A[^@\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]+@[^@\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]+\\z')),
    CONSTRAINT ck_user_account_password_hash CHECK (REGEXP_LIKE(password_hash, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_user_account_full_name CHECK (REGEXP_LIKE(full_name, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_user_account_role CHECK (CAST(role AS BINARY) IN ('STUDENT', 'LECTURER', 'ADMIN')),
    CONSTRAINT ck_user_account_status CHECK (CAST(status AS BINARY) IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_user_account_phone CHECK (phone IS NULL OR REGEXP_LIKE(phone, '\\A[+]?[(). -]*[0-9][0-9(). -]*\\z'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- This collation is the shared username and email comparison used for login.
CREATE TABLE LOGIN_IDENTIFIER (
    identifier VARCHAR(254) NOT NULL,
    user_id BIGINT NOT NULL,
    PRIMARY KEY (identifier),
    KEY ix_login_identifier_user (user_id),
    CONSTRAINT fk_login_identifier_account FOREIGN KEY (user_id)
        REFERENCES USER_ACCOUNT (user_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE MAJOR (
    major_id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    PRIMARY KEY (major_id),
    CONSTRAINT chk_major_name_not_blank
        CHECK (REGEXP_LIKE(name, '[^[:space:]]'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE STUDENT (
    student_id BIGINT NOT NULL,
    student_no BIGINT NOT NULL,
    major_id BIGINT NOT NULL,
    degree_level VARCHAR(13) NOT NULL,
    year_of_study INT NOT NULL,
    class_name VARCHAR(50) NULL,
    PRIMARY KEY (student_id),
    CONSTRAINT uq_student_no UNIQUE (student_no),
    KEY ix_student_major (major_id),
    CONSTRAINT fk_student_account FOREIGN KEY (student_id) REFERENCES USER_ACCOUNT (user_id) ON DELETE RESTRICT,
    CONSTRAINT fk_student_major FOREIGN KEY (major_id) REFERENCES MAJOR (major_id) ON DELETE RESTRICT,
    CONSTRAINT ck_student_no CHECK (student_no > 0),
    CONSTRAINT ck_student_degree_level CHECK (CAST(degree_level AS BINARY) IN ('UNDERGRADUATE', 'MASTER', 'DOCTORAL')),
    CONSTRAINT ck_student_year_of_study CHECK (year_of_study > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE LECTURER (
    lecturer_id BIGINT NOT NULL,
    employee_no BIGINT NOT NULL,
    department VARCHAR(100) NOT NULL,
    title VARCHAR(19) NULL,
    office VARCHAR(100) NULL,
    PRIMARY KEY (lecturer_id),
    CONSTRAINT uq_lecturer_employee_no UNIQUE (employee_no),
    CONSTRAINT fk_lecturer_account FOREIGN KEY (lecturer_id) REFERENCES USER_ACCOUNT (user_id) ON DELETE RESTRICT,
    CONSTRAINT ck_lecturer_employee_no CHECK (employee_no > 0),
    CONSTRAINT ck_lecturer_department CHECK (REGEXP_LIKE(department, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_lecturer_title CHECK (
        CAST(title AS BINARY) IN ('TEACHING_ASSISTANT', 'LECTURER', 'ASSOCIATE_PROFESSOR', 'PROFESSOR')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE ADMIN (
    admin_id BIGINT NOT NULL,
    admin_no BIGINT NOT NULL,
    department VARCHAR(100) NOT NULL,
    position VARCHAR(50) NULL,
    PRIMARY KEY (admin_id),
    CONSTRAINT uq_admin_no UNIQUE (admin_no),
    CONSTRAINT fk_admin_account FOREIGN KEY (admin_id) REFERENCES USER_ACCOUNT (user_id) ON DELETE RESTRICT,
    CONSTRAINT ck_admin_no CHECK (admin_no > 0),
    CONSTRAINT ck_admin_department CHECK (REGEXP_LIKE(department, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE COURSE (
    course_id BIGINT NOT NULL AUTO_INCREMENT,
    course_code VARCHAR(50) NOT NULL,
    lecturer_id BIGINT NOT NULL,
    course_name VARCHAR(150) NOT NULL,
    academic_year_start INT NOT NULL,
    term VARCHAR(6) NOT NULL,
    description TEXT NULL,
    status VARCHAR(8) NOT NULL,
    invitation_code VARCHAR(255) COLLATE utf8mb4_bin NULL,
    invitation_expires_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    archived_at DATETIME(6) NULL,
    PRIMARY KEY (course_id),
    CONSTRAINT uq_course_invitation_code UNIQUE (invitation_code),
    KEY ix_course_code (course_code),
    KEY ix_course_lecturer_status (lecturer_id, status),
    CONSTRAINT fk_course_lecturer FOREIGN KEY (lecturer_id) REFERENCES LECTURER (lecturer_id) ON DELETE RESTRICT,
    CONSTRAINT ck_course_code CHECK (REGEXP_LIKE(course_code, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_course_name CHECK (REGEXP_LIKE(course_name, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_course_academic_year CHECK (academic_year_start BETWEEN 1 AND 2147483646),
    CONSTRAINT ck_course_term CHECK (CAST(term AS BINARY) IN ('AUTUMN', 'SPRING', 'SUMMER')),
    CONSTRAINT ck_course_status CHECK (CAST(status AS BINARY) IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT ck_course_archive_time CHECK ((status = 'ARCHIVED') = (archived_at IS NOT NULL)),
    CONSTRAINT ck_course_invitation CHECK (
        (invitation_expires_at IS NULL OR invitation_code IS NOT NULL)
        AND (status = 'ACTIVE' OR invitation_code IS NULL)
    ),
    -- Store the stripped value used by InvitationCode. This also excludes trailing
    -- spaces that utf8mb4_bin would otherwise ignore in its unique index.
    CONSTRAINT ck_course_invitation_code CHECK (
        invitation_code IS NULL OR REGEXP_LIKE(
            invitation_code, '\\A[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000](?:.*[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000])?\\z', 'n'
        )
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE ENROLLMENT (
    enrollment_id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    status VARCHAR(9) NOT NULL,
    enrolled_at DATETIME(6) NOT NULL,
    deactivated_at DATETIME(6) NULL,
    PRIMARY KEY (enrollment_id),
    CONSTRAINT uq_enrollment_course_student UNIQUE (course_id, student_id),
    -- Scan the active roster in student-ID order for assignment publication.
    KEY ix_enrollment_course_status_student (course_id, status, student_id),
    KEY ix_enrollment_student_status_course (student_id, status, course_id),
    CONSTRAINT fk_enrollment_course FOREIGN KEY (course_id) REFERENCES COURSE (course_id) ON DELETE RESTRICT,
    CONSTRAINT fk_enrollment_student FOREIGN KEY (student_id) REFERENCES STUDENT (student_id) ON DELETE RESTRICT,
    CONSTRAINT ck_enrollment_status CHECK (CAST(status AS BINARY) IN ('ACTIVE', 'WITHDRAWN', 'REMOVED')),
    CONSTRAINT ck_enrollment_deactivation CHECK (
        (status = 'ACTIVE' AND deactivated_at IS NULL)
        OR (status IN ('WITHDRAWN', 'REMOVED') AND deactivated_at IS NOT NULL AND deactivated_at >= enrolled_at)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE TEACHING_ASSISTANT_ASSIGNMENT (
    course_id BIGINT NOT NULL,
    assistant_id BIGINT NOT NULL,
    assigned_at DATETIME(6) NOT NULL,
    PRIMARY KEY (course_id, assistant_id),
    KEY ix_teaching_assistant_student (assistant_id),
    CONSTRAINT fk_teaching_assistant_course FOREIGN KEY (course_id) REFERENCES COURSE (course_id) ON DELETE RESTRICT,
    CONSTRAINT fk_teaching_assistant_student FOREIGN KEY (assistant_id) REFERENCES STUDENT (student_id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE ASSIGNMENT (
    assignment_id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    creator_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NULL,
    deadline DATETIME(6) NOT NULL,
    importance VARCHAR(9) NOT NULL,
    status VARCHAR(9) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (assignment_id),
    KEY ix_assignment_course_status (course_id, status),
    KEY ix_assignment_deadline (deadline),
    KEY ix_assignment_creator (creator_id),
    CONSTRAINT fk_assignment_course FOREIGN KEY (course_id) REFERENCES COURSE (course_id) ON DELETE RESTRICT,
    CONSTRAINT fk_assignment_creator FOREIGN KEY (creator_id) REFERENCES USER_ACCOUNT (user_id) ON DELETE RESTRICT,
    CONSTRAINT ck_assignment_title CHECK (REGEXP_LIKE(title, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_assignment_importance CHECK (CAST(importance AS BINARY) IN ('VERY_LOW', 'LOW', 'MEDIUM', 'HIGH', 'VERY_HIGH')),
    CONSTRAINT ck_assignment_status CHECK (CAST(status AS BINARY) IN ('DRAFT', 'PUBLISHED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE ASSIGNMENT_PROGRESS (
    assignment_progress_id BIGINT NOT NULL AUTO_INCREMENT,
    assignment_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    status VARCHAR(11) NOT NULL,
    completed_at DATETIME(6) NULL,
    notes TEXT NULL,
    blocker_reason TEXT NULL,
    PRIMARY KEY (assignment_progress_id),
    CONSTRAINT uq_assignment_progress_assignment_student UNIQUE (assignment_id, student_id),
    -- Filter the teaching roster or a student's work by progress state.
    KEY ix_assignment_progress_assignment_status (assignment_id, status),
    KEY ix_assignment_progress_student_status (student_id, status),
    CONSTRAINT fk_assignment_progress_assignment FOREIGN KEY (assignment_id) REFERENCES ASSIGNMENT (assignment_id) ON DELETE RESTRICT,
    CONSTRAINT fk_assignment_progress_student FOREIGN KEY (student_id) REFERENCES STUDENT (student_id) ON DELETE RESTRICT,
    CONSTRAINT ck_assignment_progress_status CHECK (CAST(status AS BINARY) IN ('NOT_STARTED', 'IN_PROGRESS', 'BLOCKED', 'COMPLETED')),
    CONSTRAINT ck_assignment_progress_completion CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL)),
    CONSTRAINT ck_assignment_progress_blocker CHECK (status = 'BLOCKED' OR blocker_reason IS NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE LEARNING_STEP (
    learning_step_id BIGINT NOT NULL AUTO_INCREMENT,
    assignment_progress_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NULL,
    planned_start DATETIME(6) NULL,
    planned_end DATETIME(6) NULL,
    status VARCHAR(11) NOT NULL,
    completed_at DATETIME(6) NULL,
    notes TEXT NULL,
    PRIMARY KEY (learning_step_id),
    KEY ix_learning_step_progress (assignment_progress_id),
    CONSTRAINT fk_learning_step_progress FOREIGN KEY (assignment_progress_id) REFERENCES ASSIGNMENT_PROGRESS (assignment_progress_id) ON DELETE RESTRICT,
    CONSTRAINT ck_learning_step_title CHECK (REGEXP_LIKE(title, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_learning_step_plan CHECK (planned_start IS NULL OR planned_end IS NULL OR planned_end > planned_start),
    CONSTRAINT ck_learning_step_status CHECK (CAST(status AS BINARY) IN ('NOT_STARTED', 'IN_PROGRESS', 'BLOCKED', 'COMPLETED')),
    CONSTRAINT ck_learning_step_completion CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE ASSIGNMENT_FEEDBACK (
    assignment_feedback_id BIGINT NOT NULL AUTO_INCREMENT,
    assignment_progress_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    content TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NULL,
    PRIMARY KEY (assignment_feedback_id),
    KEY ix_assignment_feedback_progress_created (assignment_progress_id, created_at),
    KEY ix_assignment_feedback_author (author_id),
    CONSTRAINT fk_assignment_feedback_progress FOREIGN KEY (assignment_progress_id) REFERENCES ASSIGNMENT_PROGRESS (assignment_progress_id) ON DELETE RESTRICT,
    CONSTRAINT fk_assignment_feedback_author FOREIGN KEY (author_id) REFERENCES USER_ACCOUNT (user_id) ON DELETE RESTRICT,
    CONSTRAINT ck_assignment_feedback_content CHECK (REGEXP_LIKE(content, '[^\\u0009-\\u000D\\u001C- \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]')),
    CONSTRAINT ck_assignment_feedback_update CHECK (updated_at IS NULL OR updated_at >= created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
