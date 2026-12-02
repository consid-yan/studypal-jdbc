# StudyPal

StudyPal is a Java web application for running courses, publishing assignments, and tracking formal coursework and private study plans. It began as a database and information systems course project.

![StudyPal administrator dashboard showing synthetic demo data](docs/studypal-admin-dashboard.png)

## Workflows

- **Administrators** manage accounts, majors, and courses, reassign lecturers, and review system metrics. Managed account creation preserves unique login identifiers and role-specific institutional numbers.
- **Lecturers** manage courses, invitations, enrollments, and teaching assistant appointments. They draft, publish, revise, and cancel assignments, inspect formal progress, and give feedback.
- **Students** enroll by invitation, update formal progress, report blockers, and read their feedback and history. They can keep private notes and manage private learning steps and schedules.
- **Teaching assistants** sign in with student accounts. A course appointment permits work on their own drafts, scoped access to formal progress, and management of their own feedback. The lecturer publishes and cancels assignments. A student cannot simultaneously hold an active enrollment and a teaching assistant appointment in the same course.
- **Optional AI planning** sends only the assignment title and description to a configured Chat Completions-compatible provider after the student requests suggestions. The student can edit and explicitly accept selected steps. Manual planning works without a provider.

## Architecture and data

StudyPal uses Java 21, Maven, MySQL/InnoDB, JDBC, Jakarta Servlets, JSP/JSTL, and Tomcat. Password verification uses Password4j Argon2id. The original CSS and layouts are shared across the server-rendered views.

| Layer | Responsibility |
| --- | --- |
| Domain | Strongly typed IDs, entities, lifecycle transitions, and invariants. |
| Application | Eleven cohesive services, authorization, transaction ownership, typed failures, and scoped read models. |
| Infrastructure | JDBC repositories and query adapters, MySQL locking, password hashing, configuration, and optional AI transport. |
| Web | Controllers and JSP/JSTL views, account and credential revalidation, CSRF, request validation, and typed error mapping. |

Accounts have an administrator, lecturer, or student profile. A shared login identifier table reserves usernames and emails across all accounts. Courses associate a responsible lecturer, invitations, student enrollments, and course-specific assistant appointments. Assignments have per-student formal progress and teaching feedback. Private student notes and learning steps sit under formal progress and are visible only to their owner. Staff access to formal progress is scoped by course and role. Historical records remain subject to the read-only and authorship rules.

Application use cases own transaction boundaries. JDBC uses MySQL shared and exclusive row locks in a defined order, and constraints arbitrate concurrent writes. Assignment publication and progress initialization commit together. The same protocols enforce enrollment and assistant exclusivity and prevent disabling the last active administrator. The executable tests exercise real concurrent MySQL connections and verify persisted outcomes.

[Business rules](docs/BUSINESS_RULES.md) · [Application services](docs/APPLICATION_SERVICES.md) · [Persistence contracts](docs/PERSISTENCE_CONTRACTS.md) · [JDBC transactions](docs/JDBC_TRANSACTIONS.md)

## Build

Install a JDK 21, Maven 3.9 or later, MySQL 8.0.16 or later with InnoDB, and a patched Tomcat 10.1 release (Servlet 6.0 and JSP 3.1). Use the JDK 21 installation for both Maven and Tomcat. The local verification used MySQL 8.0.45 and Tomcat 10.1.61.

```sh
java -version
mvn -v
mvn -B clean package
```

The WAR is at `target/studypal.war`.

## Initialize and configure

For a fresh installation, create an empty schema and apply the schema SQL. Use strict SQL mode, ordinary backslash escaping, and enabled foreign-key checks. The commands use a shell that supports input redirection, such as Bash or Windows Command Prompt.

```sh
mysql -u root -p -e "CREATE DATABASE studypal_db CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci"
mysql -u root -p --default-character-set=utf8mb4 studypal_db < sql/schema.sql
```

Configure a dedicated MySQL user for the application schema. Supply `STUDYPAL_DB_URL`, `STUDYPAL_DB_USER`, and `STUDYPAL_DB_PASSWORD` to the JVM process environment. A local URL is `jdbc:mysql://127.0.0.1:3306/studypal_db`. You can instead select an external copy of the configuration template with `STUDYPAL_CONFIG`. Nonblank JVM properties take precedence over environment variables and the selected file. Keep actual settings outside the WAR and repository.

For a new empty account table, leave the application offline and run the operator bootstrap in a terminal with the same database settings you will use for deployment. Create an empty extraction directory outside Tomcat's watched deployment directory, then run these commands from the repository root. On Windows use `;` in the Java classpath.

```sh
repo="$PWD"
mkdir -p target/bootstrap
cd target/bootstrap
jar xf "$repo/target/studypal.war"
java -cp 'WEB-INF/classes:WEB-INF/lib/*' com.studypal.infrastructure.bootstrap.InitialAdministrator
```

The CLI prompts for the administrator's details and password and refuses to provision after any account exists. For a disposable development database, use the demo fixtures in place of bootstrap.

```sh
mysql -u root -p --default-character-set=utf8mb4 studypal_db < sql/demo-data.sql
```

Use `demo.admin`, `demo.lecturer`, `demo.student`, or `demo.assistant` with the public fixture password `StudyPal-Demo-2026!`. Use these accounts only in an isolated fixture database.

For an existing account database, stop writers and follow the offline P03 collision preflight and transactional identifier backfill before cutover. Earlier prototype schemas need a separate data migration review. W07 requires no database schema change. [Existing-database migration](docs/PERSISTENCE_CONTRACTS.md#migrating-an-existing-account-schema)

To enable AI planning, supply `STUDYPAL_AI_API_URL`, `STUDYPAL_AI_API_KEY`, and `STUDYPAL_AI_MODEL` on the server. Set `STUDYPAL_AI_ENABLED=false` to disable the integration explicitly. [Configuration template](src/main/resources/studypal-local.properties.example) · [Password and AI configuration](docs/PASSWORD_SECURITY_AND_AI.md)

## Deploy locally

Copy `target/studypal.war` to Tomcat's `webapps` directory and start Tomcat with the configured environment. With the default WAR name the context path is `/studypal`. For local HTTP development, bind the connector to loopback and set `-Dstudypal.web.allowLocalHttp=true` in `CATALINA_OPTS`. Start with `bin/catalina.sh run` or `bin\catalina.bat run` and open `http://localhost:8080/studypal/` if you kept port 8080. Use HTTPS for any shared deployment. [Tomcat, proxy, and logging configuration](docs/DEPLOYMENT_CONFIGURATION.md#https-and-reverse-proxy)

## Verify

Maven compiles the standalone Java checks. Run their main classes with the test classpath. These commands use PowerShell. Use `:` instead of `;` in a Unix classpath.

```powershell
mvn -B clean package dependency:build-classpath '-Dmdep.outputFile=target/web-test-classpath.txt'
$cp = "target/classes;target/test-classes;" + (Get-Content target/web-test-classpath.txt -Raw).Trim()
java -cp $cp com.studypal.ErrorHandlingChecks
java -cp $cp com.studypal.DeploymentConfigurationChecks target/studypal.war
```

The integration checks require a disposable MySQL server and fresh schemas. HTTP checks deploy the WAR on Tomcat. AI integration checks use a deterministic loopback provider. The verification guide lists all executable checks, fixture requirements, and the full Jasper precompilation command. [Verification guide and release results](docs/WEB_MIGRATION.md#verification-commands)

## Security and deployment limits

Login throttling is in-process. Generic login failures run normal-cost Argon2id work for unknown and disabled accounts, with timing variation from storage, accepted historical hash profiles, and runtime scheduling. Password replacement signs the initiating browser out and invalidates other sessions at their next protected request. An account's disabled status is checked on each protected request. Requests already admitted can finish under the existing Application transaction and authorization rules.

The original presentation uses inline styling and scripts and relies on external asset hosts allowed by the CSP. Local deployment verification covers the packaged WAR with test HTTPS, a reverse proxy, and synthetic data. Deployment on an actual host needs verification of its TLS certificate, backend access, logging, assets, and credentials. The operator must rotate any credentials exposed in historical artifacts or commits. [Deployment configuration and credential history](docs/DEPLOYMENT_CONFIGURATION.md)
