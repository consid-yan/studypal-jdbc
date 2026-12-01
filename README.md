# StudyPal JDBC

StudyPal is a JSP + JDBC + MySQL learning task management system for the COMP2013J Database and Information Systems course project. It uses a lightweight JSP Model 1 architecture with plain JDBC (no ORM, no heavyweight MVC framework).

## Features

- Role-based login for students, lecturers, and administrators
- Course creation, enrollment, and course progress display
- Main task and sub-task management
- Student task progress updates and completion tracking
- Administrator user, course, and system overview pages
- Optional AI-assisted sub-task generation (OpenAI-compatible chat endpoint)

## Tech Stack

- Java 21
- Jakarta Servlet 6.0 / JSP (Jakarta namespace)
- JDBC
- MySQL 8+
- Apache Tomcat 10
- Maven WAR packaging

## Prerequisites

- JDK 21
- Maven 3.9+
- MySQL 8 or later
- Apache Tomcat 10 (required — it provides the Jakarta Servlet/JSP runtime this project targets)

## Project Structure

```text
src/main/java/com/studypal/     Java models, services, and database utilities
src/main/webapp/                JSP pages and static assets
src/main/resources/             Local configuration template
sql/                            Database schema and demo data
pom.xml                         Maven build configuration
```

## Database Setup

The schema script creates the `studypal_db` database itself, so you do not need to create it first.

1. Run the schema script:

   ```bash
   mysql -u root -p < sql/creat-tables.sql
   ```

2. Load demo data (recommended — provides the demo accounts below):

   ```bash
   mysql -u root -p studypal_db < sql/demo-data.sql
   ```

## Local Configuration (optional)

The application ships with working defaults (host `localhost:3306`, database `studypal_db`, user `root`, empty password). If your MySQL matches these, no extra configuration is needed.

To use different connection settings, or to enable the AI sub-task generation feature, copy the example file and fill in your values:

```bash
cp src/main/resources/studypal-local.properties.example src/main/resources/studypal-local.properties
```

The local configuration file is ignored by Git and should not be committed.

## Build

```bash
mvn clean package
```

This produces `target/studypal.war`.

## Run / Deploy

1. Make sure MySQL is running and the schema + demo data are loaded.
2. Deploy `target/studypal.war` to Tomcat 10 — either copy it into Tomcat's `webapps/` directory and start Tomcat, or run it from your IDE's Tomcat 10 configuration.
3. Open the app at:

   ```text
   http://localhost:8080/studypal/
   ```

## Course domain integration

`CourseId` identifies an individual course instance. Code searches may return several instances, including ones with the same semester and lecturer. A course starts `ACTIVE` and can be archived once. Archiving preserves enrollment, assignment, and progress history. The course's description is optional.

### Course permissions

Apply these permissions in application services using the user's account and their relationship to the specific `CourseId`. A teaching assistant is a student with a course assignment and keeps the global `STUDENT` role. Administrators retain their course administration duties, including course creation and lecturer reassignment.

| Operation | Responsible lecturer | Teaching assistant | Enrolled student |
| --- | --- | --- | --- |
| View course information | Yes | Yes | Yes |
| Create assignment drafts | Yes | Yes | No |
| Publish assignments | Yes | No | No |
| Cancel assignments | Yes | No | No |
| View student assignment progress | Yes | Yes | Own only |
| View reported blocker reasons | Yes | Yes | Own only |
| View private learning steps | No | No | Own only |
| Modify student progress | No | No | Own only |
| Appoint or remove teaching assistants | Yes | No | No |
| Archive the course | Yes | No | No |

### Database changes for integration

- Drop the global unique constraint on `COURSE.course_code` and use a non-unique search index if needed. Keep `course_id` as the primary key and allow repeated code, semester, and lecturer combinations.
- Add course status, academic-year start, and term columns. Backfill existing courses as `ACTIVE` and translate legacy semester labels according to the academic calendar before retiring the string column. Keep `lecturer_id` mandatory and ensure course and association timestamps are present.
- Keep the `ENROLLMENT` foreign key to `STUDENT` and enforce uniqueness on `(course_id, student_id)`. The current unique constraint on `(student_id, course_id)` already prevents the same duplicates.
- Add `TEACHING_ASSISTANT_ASSIGNMENT` with a composite key `(course_id, assistant_id)`, foreign keys to `COURSE` and `STUDENT`, and a required assignment timestamp. Removing an association leaves the student account in place.
- Store assignment lifecycle state and one current assignment-progress row per assignment and student when integrating the Assignment domain. Calculate course totals at read time.

### Service, JDBC, and JSP changes for integration

- In `CourseService`, replace code-based enrollment with enrollment by `CourseId`. If the UI starts with a code search, show the matching instances and submit the chosen ID. Map typed IDs, semester, status, and `Instant` at the JDBC boundary. Provide the lecturer name and student count through a course-list projection backed by the lecturer join and enrollment count.
- Validate lecturer and student accounts when establishing their course relationships. Use the lecturer reference for the responsible lecturer and reserve assistant associations for students. Coordinate enrollment, assistant appointment, archiving, and assignment publication in the service transaction so concurrent writes honor the same checks. Reject new enrollments and publication when a course is archived. Reject duplicate relationships and prevent the same student from being both an enrolled learner and a teaching assistant in the same course.
- Replace the legacy step-based SQL in `CourseService.getStudentCourseProgress` with published assignments and the selected student's `AssignmentProgress`. Count published assignments without a progress row as pending. `CourseProgress.forStudent` can derive the query result from the typed records. Drafts, cancelled assignments, and private learning steps are outside this calculation.
- Wire assignment draft, publish, and cancel actions to the Assignment lifecycle in `TaskService`. Resolve the actor's authority from the course relationship, including when a teaching assistant created the draft.
- Update the course JSP forms and listings to use structured semester inputs and labels, course-instance selection, and the course-list projection. Update the action handlers and controls to follow the course permissions above. The progress displays already format assignment completion as a percentage.
- The current `CourseService` row mappers still use the former constructors for `Course` and `CourseProgress`. Course list JSPs also still request the former lecturer-name and enrollment-count getters. These references require the JDBC and projection changes above before those legacy paths can build against the new model.

## Error handling

`com.studypal.error` defines `ErrorCode` and the unchecked `StudyPalException`. Domain, Application, Infrastructure, and Web each own an error-code enum and a final exception that returns that enum from `code()`. Use the enum constant for error handling and reserve exception messages for diagnostics.

When infrastructure adapters implement application ports, they should translate technical failures into `ApplicationException` and preserve the underlying cause. Use `PERSISTENCE_FAILURE` for persistence faults and `EXTERNAL_SERVICE_FAILURE` for upstream faults. Preserve business conflict semantics with `DUPLICATE_RESOURCE` or `CONFLICT` when the adapter can identify the violated constraint. Treat corrupt or invalid stored data as a server failure. Keep credentials, API keys, password hashes, and other secrets out of exception messages.

### Future HTTP error mapping

The Web layer will map typed enum constants in their request context. For example, `INVALID_VALUE` raised while validating request input maps to 400. A failure raised while reading invalid persisted data, or an unexpected internal exception, requires a server-error response. Use a safe response message and retain the original cause for diagnostics.

| Error code | HTTP status |
| --- | --- |
| `DomainErrorCode.INVALID_ID` | 400 |
| `DomainErrorCode.INVALID_VALUE` | 400 |
| `DomainErrorCode.INVALID_TIME_RANGE` | 400 |
| `DomainErrorCode.INVALID_STATE_TRANSITION` | 409 |
| `RequestErrorCode.MISSING_PARAMETER` | 400 |
| `RequestErrorCode.INVALID_PARAMETER` | 400 |
| `RequestErrorCode.MALFORMED_REQUEST` | 400 |
| `ApplicationErrorCode.UNAUTHENTICATED` | 401 |
| `ApplicationErrorCode.INVALID_CREDENTIALS` | 401 |
| `ApplicationErrorCode.ACCESS_DENIED` | 403 |
| `ApplicationErrorCode.ACCOUNT_DISABLED` | 403 |
| `ApplicationErrorCode.RESOURCE_NOT_FOUND` | 404 |
| `ApplicationErrorCode.DUPLICATE_RESOURCE` | 409 |
| `ApplicationErrorCode.CONFLICT` | 409 |
| `ApplicationErrorCode.COURSE_ARCHIVED` | 409 |
| `ApplicationErrorCode.ALREADY_ENROLLED` | 409 |
| `ApplicationErrorCode.NOT_ENROLLED` | 403 |
| `ApplicationErrorCode.PERSISTENCE_FAILURE`, `InfrastructureErrorCode.PERSISTENCE_FAILURE` | 500 |
| `InfrastructureErrorCode.DATA_INTEGRITY_FAILURE` | 500 |
| `InfrastructureErrorCode.CONFIGURATION_FAILURE` | 500 |
| `InfrastructureErrorCode.DATABASE_UNAVAILABLE` | 503 |
| `InfrastructureErrorCode.EXTERNAL_SERVICE_UNAVAILABLE` | 503 |
| `InfrastructureErrorCode.INVALID_EXTERNAL_RESPONSE` | 502 |
| `InfrastructureErrorCode.EXTERNAL_SERVICE_TIMEOUT` | 504 |
| `ApplicationErrorCode.EXTERNAL_SERVICE_FAILURE` | 502 |

### Run the focused error checks

Run these commands from the repository root with JDK 21.

```sh
javac --release 21 --source-path src/main/java -d target/error-checks src/test/java/com/studypal/ErrorHandlingChecks.java
java -cp target/error-checks com.studypal.ErrorHandlingChecks
```

## Demo Accounts

After loading `sql/demo-data.sql`, you can log in with:

| Role     | Username   | Password      |
| -------- | ---------- | ------------- |
| Admin    | `admin`    | `admin123`    |
| Lecturer | `lecturer` | `lecturer123` |
| Student  | `student`  | `student123`  |
