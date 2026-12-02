-- Optional fixtures for a fresh development database after schema.sql.
-- Every timestamp is UTC. Account passwords are independently salted Argon2id hashes.
START TRANSACTION;

INSERT INTO USER_ACCOUNT (user_id, username, email, password_hash, full_name, role, status, phone, created_at) VALUES
    (1, 'demo.admin', 'admin@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$dx4A210T2WCCbHRkU/XGDw$kUk7wjdsbDsUy73RyBCP0KkxE3eb4RNp89EQk6r+sYg', 'Avery Chen', 'ADMIN', 'ACTIVE', NULL, '2025-06-02 09:00:00'),
    (2, 'demo.lecturer', 'jordan@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$LBRiIt8GGqv7+NgttnyiaQ$9szimov1Ly0mnZ+B6QaWGIps3qZQOCpBGUBqlDqAmkU', 'Jordan Tan', 'LECTURER', 'ACTIVE', NULL, '2025-06-02 09:10:00'),
    (3, 'demo.lecturer2', 'morgan@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$lmeybJfNY/aIL8EHvy8N4g$HxkhnAZOJYg1jRfy0o5tBpsy4rRJmopQwWXbmxNX58E', 'Morgan Lim', 'LECTURER', 'ACTIVE', NULL, '2025-06-02 09:20:00'),
    (4, 'demo.student', 'casey@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$kbTE8iqC1B6rkkOs6TilTw$wOWA2zq5J4pULkTt8leYJeMIcE1NYonx7xvGzxhvdYE', 'Casey Ng', 'STUDENT', 'ACTIVE', '+1 202-555-0104', '2025-06-12 08:00:00'),
    (5, 'demo.riley', 'riley@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$4UhJ9BHtoJvL8a3/+PKtKA$PwG5nNS9p0aiy46G6k+hTjF/gEX1yK3mJCxL696oJrE', 'Riley Ho', 'STUDENT', 'ACTIVE', NULL, '2025-06-12 08:10:00'),
    (6, 'demo.sam', 'sam@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$pV64nXBlZWR9h+Hf3mRuTA$6q+boXktDp2LA6+nlqDmbSFrR4ovYWycpFstvx9BdM8', 'Sam Lee', 'STUDENT', 'ACTIVE', NULL, '2025-06-12 08:20:00'),
    (7, 'demo.taylor', 'taylor@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$56N99Ad6uHmdY5kyAAMozw$0pTJASGrdmDtkLgePh9SzHZkZ4wkfCENUjLh9ekudUg', 'Taylor Koh', 'STUDENT', 'ACTIVE', NULL, '2025-06-12 08:30:00'),
    (8, 'demo.assistant', 'drew@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$zsBd277/i1vAzU3aRTSNWQ$r4W7jz/1x4LxdCQqbwDPID0hyxcLsoP1kQS0rIzQ54Q', 'Drew Wong', 'STUDENT', 'ACTIVE', NULL, '2025-06-12 08:40:00'),
    (9, 'demo.disabled', 'blair@studypal.test', '$argon2id$v=19$m=19456,t=2,p=1$37NhfbcbL11jow3Kfz2W/Q$DArvJciuyphf0dqBUsRTe57G+XHUpFFDqosDTKiv8uk', 'Blair Goh', 'STUDENT', 'DISABLED', NULL, '2025-06-12 08:50:00');

INSERT INTO LOGIN_IDENTIFIER (identifier, user_id)
SELECT username AS identifier, user_id FROM USER_ACCOUNT WHERE user_id BETWEEN 1 AND 9
UNION ALL
SELECT email, user_id FROM USER_ACCOUNT WHERE user_id BETWEEN 1 AND 9 AND email <> username
ORDER BY identifier;

INSERT INTO MAJOR (major_id, name) VALUES
    (1, 'Computer Science'),
    (2, 'Information Systems'),
    (3, 'Data Science');

INSERT INTO ADMIN (admin_id, admin_no, department, position) VALUES
    (1, 710001, 'Academic Affairs', 'Systems Administrator');

INSERT INTO LECTURER (lecturer_id, employee_no, department, title, office) VALUES
    (2, 350021, 'School of Computing', 'LECTURER', 'Computing Building, 3-12'),
    (3, 350034, 'School of Computing', 'ASSOCIATE_PROFESSOR', NULL);

INSERT INTO STUDENT (student_id, student_no, major_id, degree_level, year_of_study, class_name) VALUES
    (4, 260104, 1, 'UNDERGRADUATE', 2, 'CS-26A'),
    (5, 260105, 1, 'UNDERGRADUATE', 2, 'CS-26A'),
    (6, 260106, 2, 'UNDERGRADUATE', 2, 'IS-26B'),
    (7, 260107, 3, 'MASTER', 1, NULL),
    (8, 250108, 2, 'MASTER', 2, NULL),
    (9, 260109, 3, 'DOCTORAL', 1, NULL);

-- Courses 1 and 2 share code, academic year, term, and lecturer, and their
-- distinct invitation codes differ only in case.
INSERT INTO COURSE (
    course_id, course_code, lecturer_id, course_name, academic_year_start, term,
    description, status, invitation_code, invitation_expires_at, created_at, archived_at
) VALUES
    (1, 'DB201', 2, 'Database Systems', 2026, 'AUTUMN',
     'Relational modelling, SQL, and transaction isolation.', 'ACTIVE', 'DbLab-2026', '2027-01-15 00:00:00',
     '2026-08-03 02:00:00', NULL),
    (2, 'DB201', 2, 'Database Systems', 2026, 'AUTUMN',
     'Evening section with independent enrollment and assignments.', 'ACTIVE', 'dblab-2026', NULL,
     '2026-08-03 02:05:00', NULL),
    (3, 'DB201', 3, 'Database Systems', 2025, 'SPRING',
     'Prior cohort with records retained after archiving.', 'ARCHIVED', NULL, NULL,
     '2025-12-09 02:00:00', '2026-05-18 02:00:00'),
    (4, 'DATA220', 3, 'Data Quality Workshop', 2026, 'SUMMER',
     NULL, 'ACTIVE', NULL, NULL, '2026-10-15 02:00:00', NULL);

INSERT INTO ENROLLMENT (enrollment_id, course_id, student_id, status, enrolled_at, deactivated_at) VALUES
    (1, 1, 4, 'ACTIVE', '2026-08-11 02:00:00', NULL),
    (2, 1, 5, 'ACTIVE', '2026-08-11 02:10:00', NULL),
    (3, 1, 6, 'ACTIVE', '2026-08-11 02:20:00', NULL),
    (4, 1, 7, 'ACTIVE', '2026-08-11 02:30:00', NULL),
    (5, 1, 8, 'WITHDRAWN', '2026-08-11 02:40:00', '2026-09-19 03:30:00'),
    (6, 1, 9, 'REMOVED', '2026-08-11 02:50:00', '2026-09-20 04:30:00'),
    (7, 2, 8, 'ACTIVE', '2026-08-12 02:00:00', NULL),
    (8, 3, 4, 'ACTIVE', '2026-01-13 02:00:00', NULL),
    (9, 3, 5, 'ACTIVE', '2026-01-13 02:10:00', NULL);

-- Drew withdrew from course 1 before becoming its assistant and still studies in course 2.
INSERT INTO TEACHING_ASSISTANT_ASSIGNMENT (course_id, assistant_id, assigned_at) VALUES
    (1, 8, '2026-09-24 02:00:00');

INSERT INTO ASSIGNMENT (assignment_id, course_id, creator_id, title, description, deadline, importance, status, created_at) VALUES
    (1, 1, 2, 'Design a library catalogue',
     'Submit an EER diagram, relational schema, and a short explanation of the key constraints.',
     '2026-12-11 15:59:59', 'HIGH', 'PUBLISHED', '2026-09-01 03:00:00'),
    (2, 1, 8, 'Compare locking strategies',
     'Describe when row locks are acquired in two concurrent transactions.',
     '2027-01-12 15:59:59', 'MEDIUM', 'DRAFT', '2026-11-19 04:30:00'),
    (3, 1, 2, 'Index design worksheet',
     'This assignment was published before being cancelled. Earlier work is retained.',
     '2026-09-30 15:59:59', 'LOW', 'CANCELLED', '2026-09-04 03:00:00'),
    (4, 2, 2, 'Write reporting queries',
     'Use joins and aggregation to produce an overdue loans report.',
     '2026-12-15 15:59:59', 'VERY_HIGH', 'PUBLISHED', '2026-10-05 03:00:00'),
    (5, 3, 3, 'Explain candidate keys',
     NULL, '2026-03-18 15:59:59', 'VERY_LOW', 'PUBLISHED', '2026-02-23 02:00:00');

-- Published assignments have one row per active enrollee. Inactive enrollments
-- and the cancelled assignment also keep the progress recorded before those changes.
INSERT INTO ASSIGNMENT_PROGRESS (
    assignment_progress_id, assignment_id, student_id, status, completed_at, notes, blocker_reason
) VALUES
    (1, 1, 4, 'COMPLETED', '2026-11-13 07:12:36.125000', 'Rechecked the reservation constraint before submission.', NULL),
    (2, 1, 5, 'IN_PROGRESS', NULL, 'Try a separate entity for editions.', NULL),
    (3, 1, 6, 'BLOCKED', NULL, NULL, 'I cannot tell whether an ISBN belongs to an edition or to a copy.'),
    (4, 1, 7, 'NOT_STARTED', NULL, NULL, NULL),
    (5, 1, 8, 'BLOCKED', NULL, 'Saved a partial diagram before withdrawing.', NULL),
    (6, 1, 9, 'IN_PROGRESS', NULL, 'Drafted the first three relationships.', NULL),
    (7, 3, 4, 'COMPLETED', '2026-09-12 06:40:00', NULL, NULL),
    (8, 3, 5, 'IN_PROGRESS', NULL, 'Keep the example for revision.', NULL),
    (9, 3, 6, 'NOT_STARTED', NULL, NULL, NULL),
    (10, 3, 7, 'NOT_STARTED', NULL, NULL, NULL),
    (11, 3, 8, 'NOT_STARTED', NULL, NULL, NULL),
    (12, 3, 9, 'NOT_STARTED', NULL, NULL, NULL),
    (13, 4, 8, 'IN_PROGRESS', NULL, 'Check whether the report should include open loans only.', NULL),
    (14, 5, 4, 'COMPLETED', '2026-03-10 04:29:12', NULL, NULL),
    (15, 5, 5, 'COMPLETED', '2026-03-14 05:08:17', NULL, NULL);

INSERT INTO LEARNING_STEP (
    learning_step_id, assignment_progress_id, title, description, planned_start, planned_end, status, completed_at, notes
) VALUES
    (1, 1, 'Review entity relationships', 'Confirm cardinalities against the scenario.',
     '2026-11-11 09:00:00', '2026-11-11 10:00:00', 'COMPLETED', '2026-11-11 09:47:00', 'Double-check optional participation.'),
    (2, 2, 'Sketch the catalogue tables', NULL,
     '2026-11-29 07:00:00', NULL, 'IN_PROGRESS', NULL, 'Start with book, edition, and copy.'),
    (3, 3, 'List ISBN examples', 'Bring a hardcover and paperback example to office hours.',
     NULL, NULL, 'BLOCKED', NULL, 'Ask how copies differ from editions.'),
    (4, 4, 'Read the assignment brief', NULL,
     NULL, '2026-12-03 11:00:00', 'NOT_STARTED', NULL, NULL),
    (5, 13, 'Build a minimal sample dataset', NULL,
     NULL, NULL, 'COMPLETED', '2026-11-28 06:20:00', NULL);

INSERT INTO ASSIGNMENT_FEEDBACK (
    assignment_feedback_id, assignment_progress_id, author_id, content, created_at, updated_at
) VALUES
    (1, 3, 8, 'Start by modelling ISBN on Edition. Use a separate inventory identifier for each lendable copy.',
     '2026-11-20 04:00:00', NULL),
    (2, 3, 2, 'State whether the edition relationship is mandatory for every copy and explain your choice.',
     '2026-11-21 04:00:00', '2026-11-22 03:30:00'),
    (3, 1, 2, 'The reservation example makes the relationship between patrons and copies clear.',
     '2026-11-14 02:00:00', NULL),
    (4, 14, 3, 'Your candidate-key explanation distinguishes uniqueness from minimality.',
     '2026-03-12 02:00:00', NULL);

COMMIT;
