# StudyPal Web migration

W01 established the Servlet 6.0 infrastructure. W02 delivered authentication, personal accounts, administrator accounts, and the Major directory. W03 delivered course management, invitations, and membership. W04 delivered assignment lifecycle, teaching progress, and feedback. W05 delivered the student dashboard, formal progress, private learning steps, and optional AI planning. W06 integrated the final dashboards and retired the legacy views. W07 focused on release and security verification. W01–W06 results below record the state of their named phases. The approved decisions and Application contracts govern subsequent Web work. [Business rules](BUSINESS_RULES.md) · [Application services](APPLICATION_SERVICES.md)

## Visual preservation for W02 through W07

The existing JSPs and their rendered interface are the design reference. Preserve the existing stylesheets, CSS classes, palette and gradients, typography and sizes, backgrounds, navigation, sidebars, headers and footers, cards and panels, buttons and inputs, tables and status indicators, borders, shadows, spacing, corner radii, responsive behavior, icons and other assets, interactions, and animations. Keep the HTML structure and classes wherever practical. Use the existing component and layout patterns for new fields, screens, and error states. A CSS change requires a concrete functional or layout need that the existing rules cannot meet. Keep it small and record the reason.

Keep the Servlet/JSP architecture. Introduce no frontend framework, replacement stylesheet, or SPA. The existing Tailwind CDN references are compatibility dependencies of the original JSPs. Preserve their rendered styles and utility-class behavior while reducing that dependency only with verified visual parity. Remove obsolete actions and copy at the assigned phase while preserving the remaining page structure and styling.

Before editing each existing page, capture a reference at desktop and narrow widths where possible. Use the same fixtures, roles, viewport dimensions, and interaction states for the after images. Compare typography, spacing, overflow, navigation, focus and hover states, tables, dialogs, and animations. For JSPs that cannot render against the frozen backend, use an existing screenshot or render their original markup and assets in a static fixture with synthetic data. Record unavailable references and the reason. Record any visual differences tied to a policy or functional requirement.

## Bootstrap and HTTP boundary

`ApplicationBootstrap` is the listener registered in `WEB-INF/web.xml`. It resolves the database through `DatabaseConfig.dataSource()` and publishes one `ApplicationComponents` record in `ServletContext`. The twelve JDBC repositories and five query adapters all receive the exact `JdbcConnectionProvider` owned by one `JdbcTransactionManager`. The eleven existing services and W02's `AccountDirectory` share the transaction manager and relevant account, course, and authorization dependencies. The AI adapter loads configuration on its first use. Startup validates database settings without opening a connection or writing data. Credentials or database connectivity failures surface when a service first needs the database. The operator-only `InitialAdministrator` remains independent.

The descriptor applies the filters in the following order to REQUEST dispatches on `/*`. View forwards are internal and retain request attributes.

| Order | Filter | Behavior |
| --- | --- | --- |
| 1 | Error handling | Wraps the chain, maps typed failures, and writes fixed responses without redispatching. |
| 2 | Encoding | Sets UTF-8 before parameter access and for response writers. Keep Tomcat's connector URI encoding at UTF-8 for query strings. [Tomcat HTTP Connector reference](https://tomcat.apache.org/tomcat-10.1-doc/config/http.html) |
| 3 | Security headers | Applies browser policies and enforces HTTPS or the explicit loopback development setting. |
| 4 | Authentication | Allows exact public paths and methods, blocks direct legacy JSP access, and resolves current authorized identity on every protected request. |
| 5 | CSRF | Issues a session token for form rendering and requires it on unsafe methods. |

Public routes are GET/HEAD for the root welcome page and `/index.jsp`, GET/HEAD for the three exact assets in the stylesheet inventory, and GET/HEAD/POST for `/login`. Direct requests to protected JSPs and the retired register and administrator reset routes return 404. Container rules also protect `WEB-INF`. Controllers forward to the protected production views under `WEB-INF/views`. The earlier `WEB-INF/jsp` prototype sources were removed.

### Session, authentication, and CSRF

- `AuthenticatedSession` holds the typed user ID and a non-secret credential marker. The container enforces a 30-minute inactivity timeout and cookie-only tracking. `WebSessions` checks the incoming cookie ID and the type of the stored identity.
- On protected requests, `AuthenticationService.revalidateSession` reloads the account and validates its state and credential marker in the same shared-lock transaction. The filter invalidates missing, disabled, and stale sessions before publishing the actor. Application services still enforce transactional role and record authorization.
- Login invokes `AuthenticationService.authenticateSession` after CSRF, form and throttle checks. `WebSessions.establish` checks the same session cookie ID and token before rotating the ID and removing the old token. A subsequent GET issues the authenticated token. Logout is POST-only and invalidates the session. Password replacement also invalidates the current session and redirects to sign-in. Other sessions established with the old credentials fail the next protected request. [Password and session details](PASSWORD_SECURITY_AND_AI.md#login-timing-and-authenticated-sessions)
- A token is 32 random bytes encoded as 43 URL-safe Base64 characters. GET `/login` creates an anonymous session if needed. Protected GETs make a session token available for rendering as request attribute `csrfToken`. On unsafe requests the filter requires exactly one matching `_csrf` form field, compares fixed-length bytes in constant time, and refuses `_csrf` in the URL query. An expired token or session requires a fresh form or login. GET, HEAD and OPTIONS are read-only. Standard HTML forms should use URL-encoded POST bodies.
- Use `<input type="hidden" name="_csrf" value="${csrfToken}">` in mutation forms, including login and logout. The generated token contains only the Base64 URL alphabet. Use the existing button and form classes on visible controls. A form token is server-side session state, independent of the immutable identity.

### Response protection and deployment

- Dynamic responses and handled errors use `Cache-Control: no-store`. The explicit public assets can use normal container caching. Responses use `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy: no-referrer`.
- Session cookies are HttpOnly, SameSite=Lax, and Secure by default. Configure direct HTTPS or trusted Tomcat proxy settings so Servlet `isSecure()` is true for authenticated TLS traffic. At a reverse proxy, restrict backend access and accept forwarded TLS metadata only from the configured proxy. The app does not read forwarding headers. Set `-Dstudypal.web.allowLocalHttp=true` only for a local developer connector. The exception checks that both addresses are loopback and that the hostname is localhost or a loopback literal. Tomcat still sets Secure on HTTPS requests in development mode.
- The enforcing transitional CSP limits default requests and form actions to the same origin and disallows base tags, objects, and framing. It permits the existing inline scripts, inline event handlers on the gateway and student courses, inline styles and dynamic CSS, data URI SVG textures, and Google Fonts stylesheet and font hosts. It permits the existing Tailwind CDN and the two exact Flatpickr 4.6.13 script and stylesheet paths. Inline SVG icons and mascots are part of the page markup. Later phases should move handlers into local scripts, use nonces or hashes for remaining script blocks, and reduce external hosts and inline style allowances as equivalent assets and rules are verified. Check browser CSP reporting and visual parity at each tightening step.
- Keep the existing [external database and AI configuration](DEPLOYMENT_CONFIGURATION.md). Do not put sensitive settings in the WAR. Install a current patched Jakarta Servlet 6.0 / JSP 3.1 Tomcat 10.1 build in deployment. Container-native failures before the filter chain, including malformed request lines and an unavailable Web context, are handled by Tomcat. Use a generic Tomcat error report valve with `showReport="false"` and `showServerInfo="false"`. Set `org.apache.tomcat.util.http.Parameters.level = WARNING` in Tomcat's `conf/logging.properties`. Tomcat 10.1.61 otherwise logs malformed form field names and values at INFO or DEBUG before the app can map the error. Keep request bodies, query strings, cookies, and credentials out of connector and reverse-proxy logs.

## HTTP errors and request parsing

| Status | Actual error codes |
| --- | --- |
| 400 | Request `MISSING_PARAMETER`, `INVALID_PARAMETER`, `MALFORMED_REQUEST`. Domain `INVALID_ID`, `INVALID_VALUE`, `INVALID_TIME_RANGE`. |
| 401 | Application `UNAUTHENTICATED`, `INVALID_CREDENTIALS`. |
| 403 | Application `ACCESS_DENIED`, `ACCOUNT_DISABLED`, `NOT_ENROLLED`. Request `CSRF_REJECTED`, `HTTPS_REQUIRED`. |
| 404 | Application `RESOURCE_NOT_FOUND`. Request `ROUTE_NOT_FOUND`. |
| 409 | Domain `INVALID_STATE_TRANSITION`. Application `DUPLICATE_RESOURCE`, `CONFLICT`, `COURSE_ARCHIVED`, `ALREADY_ENROLLED`. |
| 500 | Persistence, data integrity, and password hashing failures, direct configuration failure, and unexpected exceptions. |
| 502 | Generic Application `EXTERNAL_SERVICE_FAILURE` and `INVALID_EXTERNAL_RESPONSE`. Optional AI configuration failure raised on use is generic upstream failure. |
| 503 | `DATABASE_UNAVAILABLE` and `EXTERNAL_SERVICE_UNAVAILABLE`, including when translated at the Application port boundary. |
| 504 | `EXTERNAL_SERVICE_TIMEOUT`, including when translated at the Application port boundary. |

Use enum codes for classification. The filter discards uncommitted output and emits a fixed UTF-8 message with the corresponding status, plus the security headers. It records exception classes, typed codes and a bounded stack summary for server failures, with no raw messages, parameter values, credentials, SQL diagnostics, or AI responses. It leaves committed responses intact. W06 reuses the original prototype status styles in actual form results and the protected request-error view.

`RequestParameters` distinguishes an absent required field from a blank, duplicated scalar or malformed value. Optional blanks are absent. Text is handed to the Application unchanged, including Unicode and surrounding whitespace. Enums use exact constant names. Booleans use `true` or `false`, so translate an omitted checkbox at the controller according to the form's semantics. Integer parsing checks range, and positive IDs are parsed as `long` before calling the typed Domain constructor, for example `requiredId("courseId", CourseId::new)`. Repeated fields preserve order and duplicates for the caller to interpret. Account, course, assignment, step, progress, and feedback rules belong to their Application and Domain contracts.

Use ISO calendar dates for date-only fields and offset-bearing ISO timestamps for instants. For `datetime-local` controls, choose and display a named institutional or course time zone before rendering the form, then pass the same `ZoneId` into `requiredLocalTimestamp` or `optionalLocalTimestamp`. Render an existing Instant back into that same zone for edits. Convert the local value to `Instant` using that zone's rules. Invalid or ambiguous daylight-saving times require correction or an explicit offset. If the zone is selected by the user, validate it against the form's supported zones. No application-wide browser-local zone is assumed in W01.

## Controllers and views

Map Servlet controllers explicitly and obtain services from `ApplicationComponents.from(getServletContext())`. Parse input, obtain the trusted request Actor for protected routes, call the relevant Application operation, and build presentation-specific data. Forward GET views to a fixed path under `/WEB-INF/views/`. Implement mutations in POST or another explicitly supported unsafe HTTP method. Use a context-relative 303 redirect to a GET destination after a successful form mutation where appropriate. Build URLs with the WAR context path, encode individual query values, and keep credentials, CSRF tokens, and session IDs out of URLs.

JSPs render presentation data through EL and JSTL where appropriate. Use `c:out` or equivalent context-appropriate escaping for untrusted text, including AI suggestions. For HTML attributes, URLs, JavaScript, and style, apply the escaping, validation, or safe rendering API appropriate to that context. Never interpolate raw user or AI text into script or CSS. Install a Jakarta-compatible JSTL dependency when a migrated view first needs it. Avoid Java scriptlets, direct service or repository calls, SQL, and business transactions in JSPs. View-level control visibility is presentation guidance. The Application decides permissions.

## Stylesheet, script and component inventory

| Asset | Existing design and reuse |
| --- | --- |
| `assets/css/workspace.css` | Used by lecturer and admin workspaces and the system message screen. Cream textured background, warm cards, Inter/Noto Sans SC, Press Start 2P wordmark, green and terracotta accent colors, fixed workspace sidebar and mobile changes at 960px with intermediate desktop rules. Reuse `workspace-shell`, `workspace-sidebar`, `sidebar-link`, `workspace-header`, `workspace-content`, `hero-card`, `warm-card`, `stat-card`, `panel-grid`, `table-like`, `form-stack`, `action-btn`, and existing pills and status classes. |
| `assets/css/style.css` | Legacy blue/teal palette, system sans-serif stack, landing and shell/panel/control styles and an 880px breakpoint. No current JSP directly references it. Keep it available during migration. |
| `assets/js/app.js` | Shared confirmation, form toggle/fill, and time-range helpers. W02 uses the existing `data-confirm` convention and removed the prototype username-based login routing and simulated registration success branches. |
| Inline JSP assets | Landing, gateway, and several student pages declare the original Tailwind theme, typography, SVG noise texture, floating mascot, entrance animations, and task/course cards. Student layouts use inline classes and mobile breakpoints. The lecturer assignment form also uses Flatpickr. Inline SVG supplies the logos, mascots, navigation icons, and status illustrations. There are no standalone image or icon files in `assets/`. |

Nav, sidebar brand and footer markup are repeated by role, with five static wrapper includes listed below. The public landing and gateway use top navigation and the gateway has a fixed footer. The authenticated pages repeat a role-specific shell with left navigation, header and a logout link. Reuse the matching role's markup and SVGs when extracting protected fragments. Convert the existing logout link to the appearance-equivalent POST control when W02 wires the session action.

## W01 inventory of the original 21 JSPs

All paths are relative to `../src/main/webapp`. **Workspace** denotes `assets/css/workspace.css` and the existing workspace shell/sidebar/nav/header described above. **Inline theme** denotes the page's local styles and the original Tailwind CDN and Google Fonts. **JS** denotes `assets/js/app.js`. A form's path is given relative to the WAR context.

| Existing file | Purpose and audience | Styles, components, navigation and fragments | Current forms and legacy dependencies | Replacement use cases and disposition |
| --- | --- | --- | --- | --- |
| `index.jsp` | Campus and role entry point, public | Inline theme, top nav, `paper-texture`, `warm-card`, role anchors and mascot animation | No forms or service calls. Sign-in and role links target `auth.jsp`. | W02 retain. Wire sign-in links to `/login` and remove obsolete registration copy. |
| `auth.jsp` | Sign-in and student registration, public | Inline theme + JS, top nav and fixed footer, `warm-card`, `auth-input`, `auth-btn`, gateway tabs | POST `/auth.jsp` for login and registration. `AuthService` authentication, role profiles and student registration. | W02 adapt sign-in using `AuthenticationService.authenticate/currentIdentity`. Retire registration tab, POST action and entry points. Add owner profile/password change with `AccountService` where scoped. |
| `admin-home.jsp` | Administrator dashboard | Workspace, `hero-card`, `stats-grid`, `stat-card`, `panel-grid`, `table-like` | No forms. `AdminService.getStats`. | W02 adapted at `/admin` with `AnalyticsService.administration`. Expanded metrics remain follow-on work. |
| `admin-users.jsp` | Account filters, provisioning and reset, administrator | Workspace + JS, `filter-bar`, `table-like`, `form-stack`, `action-btn` | GET `/admin-users.jsp` for filters, POST to same path with `?role=ADMIN` for create/reset. `AdminService.getAllUsers/getStats/createAccount/resetPassword`. | W02 adapted at `/admin/users` using `AccountDirectory`, typed `AccountService` operations, and `MajorService`. Reset action retired. |
| `admin-overview.jsp` | Administrative system metrics | Workspace, `hero-card`, `stats-grid`, `stat-card`, `table-like` | No forms. `AdminService.getStats`. | W06 consolidated into `/admin` and retired the standalone view. |
| `admin-courses.jsp` | Administrator course directory and creation | Workspace + JS, `panel-grid`, `table-like`, `course-row`, `form-stack` | POST `/admin-courses.jsp?role=ADMIN`. Legacy `CourseService` create/list/count and `AuthService.LecturerDetails` picker. | W03 retired after migrating `/courses` directory/creation, editing, reassignment, and authorized membership with the W02 eligible lecturer picker. |
| `lecturer-home.jsp` | Lecturer dashboard and course/task summary | Workspace, `hero-card`, `stats-grid`, `panel-grid`, `panel-stack`, `course-row` | No forms. Legacy `CourseService` owned course and enrollment counts, `TaskService` task lists and averages. | W06 migrated to `/lecturer` through the existing AnalyticsService and a scoped dashboard read. |
| `lecturer-courses.jsp` | Lecturer course entry route | Static include of `WEB-INF/jsp/course-list.jsp`, inherits Workspace + JS and lecturer nav | Inherits the include's read-only display and dependencies. | W03 retired after mapping lecturer courses at `/courses`. |
| `WEB-INF/jsp/course-list.jsp` | Lecturer course list and outcomes | Workspace + JS, `stats-grid`, `panel-grid`, `course-list-stack`, `warm-card`; included by lecturer course wrapper | No forms. Legacy `CourseService` course/roster queries and `TaskService` creator list/progress. | W03 migrated to the protected course workspace, membership views, and lecturer analytics. W04 links from the course workspace to assignments by CourseId. |
| `main-tasks.jsp` | Lecturer assignment list/creation entry route | Static include of `WEB-INF/jsp/main-task-list.jsp`, inherits Workspace + JS, Flatpickr and lecturer nav | Inherits POST `/main-tasks.jsp?role=LECTURER` and the include's calls. | W04 retired after migrating to `/assignments`. |
| `WEB-INF/jsp/main-task-list.jsp` | Lecturer assignment list and creation | Workspace + JS, Flatpickr CSS/JS and inline setup, `panel-grid`, `form-stack`, `form-grid`, `table-row` | Legacy `CourseService` owned courses and `TaskService` managed creation, listing and template generation. | W04 migrated assignment listing and lifecycle with `AssignmentService`. Automatic shared templates retired. |
| `lecturer-task-detail.jsp` | Teaching assignment progress and student roster | Workspace, `hero-card`, `stats-grid`, `table-like`, progress panels and inline mail action | Legacy `TaskService` supplied assignment, progress, at-risk totals and shared step aggregates. | W04 migrated to assignment detail, scoped formal progress with `AnalyticsService`, and authorized feedback. |
| `student-home.jsp` | Student workload and course dashboard | Inline theme, student sidebar/header, `warm-card`, `stat-card`, progress indicators and responsive layout | No forms. Legacy `CourseService` enrollment counts, `TaskService` tasks/deadlines/statistics and `AuthService.StudentDetails`. | W07 adapt with `AnalyticsService.studentAssignments/studentCourseProgress`, `CourseService.list` and `AccountService.studentProfile`. |
| `student-courses.jsp` | Student enrollment and course list | Inline theme + JS, student nav, `course-stats`, `course-join-row`, `course-toolbar`, `course-grid`, `course-card` | POST `/student-courses.jsp?role=STUDENT` with course code. Legacy `CourseService.enrollInCourse/getEnrolledCourses` and `TaskService` counts/completion. | W03 migrated to the protected student course list and invite entry form, with CourseId-based navigation, enrollment history, assistant context, and authorized progress totals. |
| `task-detail.jsp` | Student assignment detail entry route | Static include of `WEB-INF/jsp/task-detail.jsp`, inherits inline theme and student nav | Inherits the include, including its GET-time write. | W04 exposes read-only assignment details and the student's own feedback. The wrapper remains quarantined for the W05 private-learning migration. |
| `WEB-INF/jsp/task-detail.jsp` | Student assignment detail and learning progress | Inline theme, student sidebar/header, `warm-card`, existing progress bars and status components | Legacy `TaskService` assignment lookup, shared template lookup and GET-time `ensureStudentSubTasksExist`. | W05 integrates formal student progress and private steps with Application. Template backfill stays retired. |
| `sub-tasks.jsp` | Student learning-step list entry route | Static include of `WEB-INF/jsp/sub-task-list.jsp`, inherits inline theme + JS and student nav | Inherits search GET and status/notes POST. | W05 retire the wrapper when replaced by the private-learning controller. |
| `WEB-INF/jsp/sub-task-list.jsp` | Student task filters and private step status/notes | Inline theme + JS, student sidebar/header, `task-toolbar`, `task-grid`, `task-card`, status styles and progress bars | Legacy filters, status and notes via `TaskService` and `CourseService`. | W05 integrate `LearningStepService`, formal student progress, opt-in `LearningPlanningService.suggest` and explicit `LearningStepService.acceptSuggestions`. |
| `study-statistics.jsp` | Student reporting entry route | Static include of `WEB-INF/jsp/study-statistics.jsp`, inherits inline theme and student nav | Inherits read-only display and dependencies. | W07 retire the wrapper when replaced by the analytics controller. |
| `WEB-INF/jsp/study-statistics.jsp` | Student course progress and deadlines | Inline theme, student sidebar/header, `warm-card` metrics, progress fills and status displays | No forms. Legacy `TaskService` pending/completion/deadline/progress queries, `CourseService` import. | W05 replaces this with the authorized student dashboard and course progress overview. |
| `states.jsp` | Message designs and denied-state target, administrator shell | Workspace, `hero-card`, `warm-card`, `state-warning`, `state-success`, `action-btn` | No forms or services. Legacy links and navigation use admin paths and role query parameters. | W07 adapt as protected or controlled error/status views with safe messages and the applicable role's navigation. |

## Migration phases

| Phase | Web integration |
| --- | --- |
| W02 | Sign-in, sign-out, owner profile and password, administrator account directory and management, Major directory, admin dashboard, and eligible lecturer query. Public registration and administrator password reset retired. |
| W03 | Course listing, search, lifecycle, lecturer reassignment, invitations, enrollment, assistants, and scoped course statistics. |
| W04 | Authorized assignment reads and lifecycle, teaching progress and statistics, feedback, and historical teaching records. |
| W05 | Formal student progress and private learning steps, including opt-in AI planning and explicit acceptance. |
| W06 | Remaining role dashboards, statistics, styled messages, and removal of the last quarantined views. |
| W07 | Authentication timing mitigation, credential-change session invalidation, HTTPS and proxy checks, and release verification. |

## W02 routes and workflows

All routes are relative to the WAR context. Protected requests use the Actor established by the W01 filter. The Application rechecks authority inside its own transactions.

| Controller | Routes | Application operations and views |
| --- | --- | --- |
| `AuthenticationServlet` | GET/POST `/login`, POST `/logout` | Sign-in uses the P03 username-or-email field and the existing `AuthenticationService`. The original gateway renders in `WEB-INF/views/account/login.jsp`. |
| `PersonalAccountServlet` | GET/POST `/account/profile` and `/account/password` | `AccountService` loads the current account and institutional profile, updates owner contact details, and verifies and changes the owner's password. Views are `account/profile.jsp` and `account/password.jsp`. |
| `AdminAccountsServlet` | GET `/admin` and `/admin/users`. GET/POST `/admin/users/new` and `/admin/users/edit`. POST `/admin/users/status`. | `AnalyticsService.administration` supplies the original dashboard stat cards in `account/admin-home.jsp`. `account/admin-users.jsp` lists and filters accounts and renders the create/edit panels. Typed `AccountService` commands provision each role, edit fields under P01, and disable or re-enable accounts. |
| `MajorAdministrationServlet` | GET/POST `/admin/majors` | `MajorService` lists, creates, renames, and removes unreferenced majors in `major/admin-majors.jsp`. Identical names remain permitted with distinct MajorIds. |

The admin default after login is `/admin`. The student and lecturer default is `/account/profile` until their dashboards migrate. The optional `returnTo` accepts a fixed set of local account/admin GET paths and is checked against the authenticated role. Unsupported values fall back to the role default. Credential rejection uses the same 401 and body for unknown identifiers, incorrect passwords, and disabled accounts. The existing authentication contract may take different amounts of time depending on whether it reaches Argon2 verification. W02 preserves that contract and adds process-local admission control.

Login admission applies after CSRF and form parsing. Each 60-second fixed window allows up to 10 attempts per source and 120 across the process. At most four credential checks run concurrently. A rejection returns 429 with `Retry-After: 60`. Sources come from Servlet `getRemoteAddr()`. The app reads no forwarded-IP headers. Sources behind a common proxy or NAT can share an allowance. Limits reset when the process restarts and can differ across processes. There is no persisted account lockout.

Successful form mutations redirect with 303. Owner updates accept only name, email, and phone in the Application command. Password changes require the current password and an exact confirmation match. At W02, a password change left existing sessions active. W07 replaced that behavior with credential marker revalidation. A disablement observed during a protected request invalidates that session, including its CSRF token. Sessions that make no request during a disable/re-enable interval are subject to the existing current-state checks when they next make a request.

Administrator creation uses an explicit role selection to render the appropriate fields and rejects submitted fields outside that role's form. Editing selects the command by the stored target role and preserves username, account and business identifiers, creation time, password, and status. Disabled targets can be edited. Lifecycle transitions preserve account history, student associations, lecturer responsibilities, and administrator continuity under the existing Application rules. Form errors use fixed messages with the mapped status, and technical failures continue through W01's error filter. Credentials stay in the request body and never populate a view or a session. Some form errors reload current stored data or a blank creation form.

### W02 read contracts and files

- `application/account/AccountDirectory.java` is the authorized read boundary. `application/account/query/AccountDirectoryQueries.java` defines the port and immutable `Entry`, `Detail`, and `EligibleLecturer` records. Active administrator authority is revalidated under an Account lock in the shared transaction before each read.
- `infrastructure/persistence/jdbc/account/JdbcAccountDirectoryQueries.java` uses parameterized SQL on the shared connection provider. Listing filters by role, account status, or a literal match on name, username, and email. Lists are capped at 50 and advance by ascending UserId with an exclusive cursor. A single detail query joins the selected role profile, including for disabled targets. List and detail SQL project only account and institutional fields. The eligible selector reads a typed UserId, full name, and department for active lecturers only. Course creation and reassignment must still revalidate eligibility under their existing locking protocol.
- `application/major/MajorService.java` adds `listForAdministration` so the admin screen has an authorized read. The existing directory reads for active users and the Major mutation contracts keep their behavior. No Domain or schema changes were needed.
- `web/controller/WebViews.java`, `web/controller/account/{AuthenticationServlet,PersonalAccountServlet,AdminAccountsServlet,AccountForms,LoginAttempts}.java`, and `web/controller/major/MajorAdministrationServlet.java` are new. `ApplicationBootstrap`, `ApplicationComponents`, `AuthenticationFilter`, `RequestParameters`, `WebSessions`, and `WEB-INF/web.xml` wire them into W01. Filter ordering, CSP, encoding, and cookie defaults are unchanged.
- `WEB-INF/views/account/` contains the five account JSPs and the contact, institutional, create/edit, and personal-shell fragments. `WEB-INF/views/major/admin-majors.jsp` is the sixth migrated view. Shared fragments under `WEB-INF/views/fragments/` render role navigation, request feedback, and POST logout/CSRF controls. `../pom.xml` adds Jakarta JSTL. Tomcat provides Servlet, JSP, and EL APIs.
- The public `index.jsp` now links to `/login`. The top-level `auth.jsp`, `admin-users.jsp`, and `admin-home.jsp` were removed after migrating the relevant views. The old public registration handler, administrator password-reset handler, hard-coded password, and plaintext authentication references in those pages are removed. Direct legacy JSPs, `/register`, and `/admin/users/reset-password` return 404. Account POST handlers have no reset operation.
- Executable checks added in `AccountWebChecks.java`, `AccountDirectoryMySqlChecks.java`, and `LoginAttemptsChecks.java`. `WebHttpChecks.java` now uses production login and logout plus test-only expiry and failure endpoints. `WebInfrastructureChecks.java` verifies twelve repositories and five query adapters share one provider.

### W02 visual comparison

Original gateway, dashboard, directory and expanded creation form, plus student and lecturer shells, were captured from the original markup with synthetic static data and the existing assets. W02 screenshots render the actual WAR in Tomcat 10.1.61 with the demo schema. The local captures and viewport measurements are in `../build/w02/visual/reference`, `build/w02/visual/migrated/`, and `build/w02/visual/metrics.json`, with comparison sheets `compare-desktop.png` and `compare-narrow.png`. The ten migrated screens fit their 1440 and 390 CSS-pixel viewports with no measured horizontal overflow. Chrome exercised sign-in, sign-out, and role navigation and reported no CSP blocks or page exceptions. No standalone legacy password, edit-account, or Major page existed. Those comparisons use the existing gateway, role-shell, directory, and creation components. Static reference data and removed account actions limit pixel-level comparison.

- The login view keeps the gateway card, pixel branding, SVG decorations, cream theme, fonts, background, footer, and responsive stacking. The field now reads “Username or Email.” The retired registration and password-reset-help controls and copy were removed, so the card is shorter.
- The dashboard and directory keep the workspace shell, existing cards, status badges, table-like rows, and form/button styles. The dashboard labels match the available counts. The directory adds account status, filtering and pagination. Manage account replaces reset. Creation has a role chooser and institutional fields. Creation and editing provide in-page anchors to reach the existing-style panels below the directory on narrow screens.
- Profile, password, and Major screens reuse the StudyPal role shells, workspace cards, table and form controls. Buttons post logout with the original icon and sidebar treatment. Sidebar links for later-phase features appear disabled. Student account views apply the existing 960px breakpoint by confining the conflicting desktop Tailwind sidebar and margin utilities to desktop. The original narrow student reference showed horizontal overflow. A scoped input rule retains the workspace form padding and type size under the student theme.
- Both stylesheet files are byte-identical to W01. SHA-256 `style.css` is `D905BDF7EB894A2D8D30DE24F447F3CB145B82DAACBCD4BF3F8F885CC6893000`. `workspace.css` is `50879F6541F9CC31837E1C3D44960E455551696BD71AF931E4FE82DE7FA48874`. `app.js` changed from `BC7F5BF10603C42AD6379A10DC4BBEE6340D2061CD24AEFC9F4B0E27CC234FAA` to `728093A710DA81D0E4896123771E1E5E14857C557917C3A946C6CFF79AA2C203` solely by deleting the two obsolete prototype account handlers. No other static assets changed.

### W02 verification and deployment status

- Java 21.0.8 `mvn -o -B clean package -Dmaven.compiler.showDeprecation=true` succeeded on the actual checkout. The WAR audit passed for external configuration, secrets exclusions, retired JSPs, and absence of embedded Tomcat, Jasper tooling, test classes and probe servlets.
- Jasper 10.1.61 compiled all six W02 JSPs plus the landing page with zero errors. All 17 quarantined JSPs translated separately. Java compilation identified 217 errors across 16 sources: 183 unresolved symbols, 29 removed service package references, and five incompatible type errors. See local logs in `../build/w02/jasper-migrated.log` and `build/w02/jasper-quarantined/javac.log`.
- `AccountWebChecks`, `AccountDirectoryMySqlChecks`, `LoginAttemptsChecks`, `WebInfrastructureChecks`, and `WebHttpChecks` passed. Checks exercise real packaged routes, cookie and CSRF changes, concurrent login submissions, logout, revalidation, bounded admission, role and status workflows, Major references, scoped queries, escaping, and retired routes. Test log inspection found no submitted passwords, password hashes, or synthetic raw exception diagnostics.
- Existing Domain/error, access policy, JDBC transaction and repository, password security, AI mock HTTP, deployment configuration, and MySQL business suites passed on separate disposable schemas. Existing concurrency checks passed, including 19 Application scenarios and administrator rediscovery, seven policy races, six P03 identifier races, and P04 disabled reinstatement.
- Cookie and HTTPS enforcement checks used loopback and trusted secure-connector metadata. Production TLS, proxy configuration, and an existing database's P03 preflight/backfill still require deployment verification. The embedded Tomcat shutdown log reported Connector/J deregistration and cleanup-thread warnings after Web use. The checks covered full instance shutdown. In-process WAR hot reload was outside deployment testing.
- W03 reused the shared account shell and authorized eligible lecturer contract. The remaining learning JSPs are quarantined as described under W03.

## W03 course and membership workspace

| Controller | Context-relative routes | Scope and views |
| --- | --- | --- |
| `web/controller/course/CourseServlet` | GET `/courses`, `/courses/detail`. GET/POST `/courses/new`, `/courses/edit`, `/courses/transfer`. POST `/courses/archive`. | Renders `workspace-courses.jsp`, `student-courses.jsp`, `detail.jsp`, and `form.jsp`. The creation panel opens alongside the staff directory. Uses `CourseService` and the W02 active lecturer selector. |
| `web/controller/course/InvitationServlet` | GET/POST `/courses/invitation` | `invitation.jsp` shows the current code and its expiry to the responsible lecturer. Operations generate, replace, and revoke through `CourseService`. |
| `web/controller/course/MembershipServlet` | GET `/courses/members` and `/courses/assistants`. POST `/courses/membership`. | `members.jsp` distinguishes enrollments and assistant appointments. `assistants.jsp` provides an authorized candidate picker. Join, withdraw, remove, reinstate, appoint, and revoke use `CourseMembershipService`. |

All views and fragments reside under `WEB-INF/views/course/`. Links and forms identify a particular course by positive typed `CourseId`. Name and CourseCode are literal search terms. Duplicate CourseCodes return separate rows, sorted by CourseId. An administrator sees all courses and may create, edit, or reassign them. Lecturers create courses for themselves and may edit, archive, and manage invitations for courses currently assigned to them. Reassignment transfers current authority and preserves authorship. Archived courses are terminal, preserve existing relationships and authorized history, and clear the invitation.

Students use request-body invitation codes and can view their own active, withdrawn, and removed enrollments and their current assistant appointments. Withdrawal, rejoining, removal, and reinstatement preserve the original enrollment and learning history. Joining and reinstating initialize missing progress inside the existing Application mutations. Reinstatement can restore a disabled student's enrollment while leaving the account disabled. An eligible assistant candidate is an active student without an active enrollment or current appointment for that course. The mutation checks those conditions again under the existing locks. Revocation ends staff access while a separate enrollment history can still provide ordinary course access.

Administrators and currently responsible lecturers can read enrollment history and assistant rosters, with separate account and enrollment badges. Current assistants get only the active student roster, with names and identifiers. Students with only an enrollment cannot see a roster. Archived rosters are read-only. Current-assistant access to an archived active roster follows the existing `activeEnrollments` contract. Former lecturers receive no course or roster access based on their former responsibility. Counts include disabled accounts with active enrollments. Completion uses only published work and active enrollments in the viewer's authorized scope. Archived course totals apply the existing active-record criteria and the course is labeled as archived.

Expiration is optional. The label explicitly names `Asia/Singapore` and UTC+08:00. W01 `RequestParameters` converts the entered local date-time to an Instant. The view formats stored instants in the same zone. The existing exact-expiration and case-sensitive checks apply. Only the authorized invitation screen receives a code. Redirects contain CourseId and status flags. Student join failures do not echo the code. Course forms use W01 CSRF, POST and 303 redirects, safe fixed messages, and the existing cookie/CSP policies.

### W03 files and query extensions

- Added `CoursePages.java`, `CourseServlet.java`, `InvitationServlet.java`, and `MembershipServlet.java` under `web/controller/course/`. `WEB-INF/web.xml` registers exact routes. `AuthenticationServlet` adds the course list to its safe return-path allowlist.
- Added seven JSPs and the reusable heading, footer, banner, fields, search, pagination, and student-theme fragments under `WEB-INF/views/course/`. The shared shell in `account/personal-start.jspf` and the three role sidebar fragments link to completed course functions using existing visual treatments.
- `CourseWorkspace.java` adds typed immutable page and course/member/statistic projections. `CourseQueries.java` and its existing `JdbcCourseQueries.java` adapter add a scoped course page and detail aggregate, student course totals, roster pages, and assistant candidate pages. Search and cursor values are bound parameters. Pages return at most 50 items and use indexed primary or membership keys for deterministic cursors. Combined row and statistics queries avoid one query per course or member. None of these projections includes invitation codes, credential data, private notes, or learning steps.
- `CourseService` adds authorized workspace reads. The page applies the same lecturer or student relationship scope in a single SQL statement. Detail reuses the existing access policy under a shared Course lock. `CourseMembershipService` adds roster and candidate reads under the existing Account-then-Course ordering. `AnalyticsService` adds bounded scalar student totals. `ApplicationBootstrap` shares the existing course query adapter with the membership service. Domain, schema, existing mutation rules, and transaction protocols retain their established contracts.
- Removed the obsolete `admin-courses.jsp`, `lecturer-courses.jsp`, `student-courses.jsp`, and `WEB-INF/jsp/course-list.jsp` after copying visual references. HTTP rejects those direct entries and protected JSP access. Later assignment and learning handlers remain quarantined.
- Added `CourseControllerChecks.java`, `CourseWorkspaceMySqlChecks.java`, and `CourseHttpChecks.java`. Updated `ApplicationMySqlFixture.java` and `DisabledReinstatementMySqlChecks.java` to provide the shared read adapter and updated the existing `WebInfrastructureChecks.java` context double for shutdown ownership checks.

### W03 Connector/J shutdown

The W02 warning was real. Connector/J 9.2.0 starts a daemon cleanup executor and registers a driver in the WAR classloader when the application opens MySQL connections. The JDBC transaction manager and provider already close per-operation connections. `ApplicationBootstrap.contextDestroyed` now stops the connector cleanup executor through Connector/J's classloader-checked shutdown and deregisters only drivers owned by the stopping Web context. A container-managed shared connector remains container-owned. This addresses the WAR classloader retention without suppressing Tomcat warnings or adding a connection pool. The packaged HTTP check exercises the driver and verifies its cleanup thread stops.

### W03 visual comparison

The original administrator list/create panel, lecturer course list, and student course grid/join panel were captured from the legacy markup with static fixture data. New detail, editing, transfer, invitation, and membership screens reuse those forms, cards, tables, badges, and sidebar patterns as references. There were no equivalent standalone legacy views for those screens. A pixel-identical comparison is unavailable.

The migration preserves the staff creation panel and student cards, including the responsive layouts and mascot. The course code join field became an invitation input and uses a native reset control. Course filters now represent real states and links open authorized course details. The lecturer progress bar counts published work and active enrollments. The old assignment action is absent while assignment pages await migration. History and assistant badges and management controls were added where required. The student grid and toolbar use their original 960px breakpoint and allow wrapping on narrow screens. Archive, removal, and assistant controls use the existing confirmation convention.

Chrome captured 14 migrated screens at both 1440 and 390 CSS pixels. All 28 captures fit their viewports. The unmodified student reference measured 599 pixels of horizontal content at a 390-pixel viewport. The migrated student layout fits that width using the existing mobile breakpoint, wrapped controls, and the W02 sidebar treatment. The check exercised cleanly rendered separators, role navigation, sign-in/sign-out, and cancellation of the archive confirmation, with no CSP blocks. See `../build/w03/visual/compare-desktop.png`, `build/w03/visual/compare-narrow.png`, and `build/w03/visual/metrics.json`. Full-size captures remain in the `reference` and `migrated` subdirectories.

Both shared stylesheets and `app.js` match their prior bytes. SHA-256 `style.css` is `D905BDF7EB894A2D8D30DE24F447F3CB145B82DAACBCD4BF3F8F885CC6893000`, `workspace.css` is `50879F6541F9CC31837E1C3D44960E455551696BD71AF931E4FE82DE7FA48874`, and `app.js` is `728093A710DA81D0E4896123771E1E5E14857C557917C3A946C6CFF79AA2C203`.

### W03 verification

- The actual checkout passed Java 21.0.8 `mvn -o -B clean package -Dmaven.compiler.showDeprecation=true`. The WAR audit confirmed the configured local/credential exclusions and found no probe servlets, test classes, test-only tools, or retired JSPs.
- Jasper 10.1.61 compiled all seven W03 pages. It separately compiled the six W02 views and the landing page, with zero errors in both sets.
- The 13 quarantined JSPs translated separately. There are 180 Java diagnostics across 12 of them, including 154 unresolved symbols, 21 references to removed service packages, and five type incompatibilities. The quarantined sources are `admin-overview.jsp`, `lecturer-home.jsp`, `lecturer-task-detail.jsp`, `main-tasks.jsp`, `states.jsp`, `student-home.jsp`, `study-statistics.jsp`, `sub-tasks.jsp`, `task-detail.jsp`, and the main-task-list, study-statistics, sub-task-list and task-detail views in `WEB-INF/jsp/`. `states.jsp` compiles and remains quarantined. See `../build/w03/jasper-w03.log`, `build/w03/jasper-w02.log`, and `build/w03/jasper-quarantined/javac.log`.
- `CourseControllerChecks` verifies typed parameters and expiration-zone conversion. `CourseWorkspaceMySqlChecks` verifies visibility, the 50-item cursor, aggregate filters, expired-at-equality and one-microsecond-before boundaries, progress initialization, and enrollment/progress identity preservation. `CourseHttpChecks` deploys the packaged WAR and exercises lifecycle, invitation and membership mutations, CSRF, output escaping, identifier tampering, disabled sessions, and legacy route rejection. It checks classloader-owned Connector/J thread shutdown. The checked HTTP diagnostics contained no submitted or fixture invitation codes or credentials and no Connector/J cleanup warning.
- W01 and W02 Web, account, and directory regression checks passed. The existing Domain, Application, JDBC transaction and repository, password, AI mock HTTP, deployment, and isolated MySQL checks also passed. Concurrency coverage includes 19 Application scenarios with invitation replacement, enrollment and assistant exclusivity, lecturer reassignment, and archiving, plus administrator rediscovery, seven policy races, six login-identifier races, and disabled-student reinstatement.
- The course selectors and role-scoped course routes can be used by W04. Assignment, individual progress, feedback, and private-learning routes remain quarantined. Public TLS and reverse-proxy configuration were outside the loopback verification.

## W04 assignment and teaching workspace

| Controller under `web/controller/assignment` | Routes | Views under `WEB-INF/views/assignment` |
| --- | --- | --- |
| `AssignmentServlet` | GET `/assignments` and `/assignments/detail`. GET and POST `/assignments/new`, `/assignments/edit`, and `/assignments/revise`. POST `/assignments/delete`, `/assignments/publish`, and `/assignments/cancel`. | `list.jsp`, `detail.jsp`, `form.jsp`, and `requirements-form.jspf`. |
| `TeachingProgressServlet` | GET `/assignments/progress`. | `progress.jsp` and `progress-row.jspf`. |
| `AssignmentFeedbackServlet` | GET and POST `/assignments/feedback` and `/assignments/feedback/edit`. POST `/assignments/feedback/delete`. | `feedback.jsp` and `feedback-content.jspf`. Student-owned feedback also uses the content fragment in `detail.jsp`. |

`AssignmentPages` prepares the shared shell, typed identifiers, timestamps, and feedback presentation. The new views reuse the W02 account shell and `end.jspf` loads the existing confirmation script. `WEB-INF/web.xml` maps the three controllers. W03 `course/detail.jsp` links by CourseId. `lecturer-sidebar.jspf` and `student-sidebar.jspf` link to the assignment directory and activate Task Detail within a specific assignment. `account/personal-start.jspf` displays the teaching assistant designation on the existing teaching shell.

### W04 assignment lifecycle

The course picker lists authorized course instances and distinguishes repeated course codes by CourseId. The selected course lists published, draft, and cancelled work in separate groups. Detail reads use AssignmentId and resolve course identity from the assignment. The creator's display name is available in the authorized teaching view. Students see published or historical assignments allowed by Application and feedback on their own progress.

The active teaching workspace includes the existing two-panel form and publishing guidance above the assignment list. Instructors can open the same form directly. A draft belongs to the course selected in the workspace and the authenticated creator. The responsible lecturer manages any course draft, and a current assistant manages drafts they created. Published revision and cancellation are available to the responsible lecturer. The create and revision forms use `datetime-local` and explicitly display Asia/Singapore (UTC+08:00). Editing with the deadline field blank preserves the stored instant and its subsecond precision. Application validates the lifecycle and rejects shortening a published deadline.

Publication calls the existing transaction that initializes formal progress for all active enrollments, including disabled enrolled accounts. Cancellation preserves progress, learning steps, and feedback and removes the assignment from current assignment statistics. Course archiving retains authorized historical views. The application physically deletes drafts and individual feedback records through their existing guarded operations.

### W04 progress, statistics, and historical feedback

An assignment report pairs the current deadline with the sanitized formal roster under the existing Application coordination locks. Statistics use the existing analytics summary for active enrollments in a published assignment. A missing progress record contributes `NOT_STARTED` and has no feedback link. The report retains `NOT_STARTED`, `IN_PROGRESS`, `BLOCKED`, and `COMPLETED`. It derives overdue from the completion time, or the observation time for unfinished work, compared strictly after the deadline. The report includes authorized blocker reasons and completion times. The JSP receives a dedicated row model containing only displayed data and the feedback target ID. It receives no private notes, private schedules, learning steps, credentials, or unrelated student records.

The responsible lecturer can open a separate historical roster for withdrawn or removed enrollment progress and for cancelled assignments. Feedback on those records and on archived courses is read-only. An assistant's teaching view is scoped to the current appointment and active target enrollments. Feedback access additionally requires an active course and a published assignment for an assistant. A student owner's read uses the separate owner scope. The current responsible lecturer retains P02 history across withdrawal, removal, cancellation, and archive. A former lecturer or revoked assistant loses teaching access. Administrators receive no individual feedback authority.

Feedback creation uses the authenticated author and an authorized progress ID, with content accepted in all four formal progress states. The author's edit and deletion commands use both progress and feedback IDs. Application checks the immutable parent and current authority and preserves the author, parent, and creation timestamp on revision. Feedback writes leave the student's progress and private steps intact.

### W04 scoped changes below Web

- `AssignmentService.teachingCreatorName` returns a display name after the existing staff and assignment visibility checks. `AssignmentRecords` resolves referenced display names and exposes the target enrollment to the feedback read.
- `AnalyticsService.teachingReport` uses the existing published-assignment query and adds the responsible lecturer's historical rows. `LecturerAssignmentProgressQueries`, its summary, and `JdbcLecturerAssignmentProgressQueries` now project completion times and enrollment states. The historical query returns existing progress for inactive enrollments on published work and enrolled students' existing progress on cancelled work. Historical rows stay outside current denominators.
- `AccessPolicy.requireTeachingFeedbackRead` exposes the existing P02 teaching branch explicitly, including when the user also owns a historical student record. `AssignmentFeedbackService` adds teaching and student-owner read projections and parent-scoped revision and deletion overloads. The existing transaction and lock order still govern authorization and retrieval.
- The Domain, database schema, 28 approved decisions, lifecycle transactions, progress initializer, password handling, and Connector/J shutdown code were preserved.

### W04 retired prototype routes

The migrated WAR retires `main-tasks.jsp`, `WEB-INF/jsp/main-task-list.jsp`, and `lecturer-task-detail.jsp`. These pages carried the shared template, automatic generation and student-step backfill controls, legacy step aggregates, CSV export, and inline mail follow-up. The completed flows use independent formal progress and teaching feedback. The remaining student and dashboard JSPs are protected by the existing JSP quarantine and are absent from migrated navigation. Their markup is available as a reference for the remaining phases.

### W04 security verification

The controllers obtain the request Actor through `WebViews`, parse IDs and form fields through `RequestParameters`, and call `ApplicationComponents`. POST bodies permit only the expected fields. The existing UTF-8, account revalidation, CSRF, cookie, CSP, and error filters protect all mapped routes. Successful mutations issue HTTP 303 to an approved GET. Public error text is fixed, and JSPs escape assignment text, names, blockers, and feedback in both display and form fields. GET requests cannot publish, delete, cancel, or change student progress. Modern routes cannot invoke the prototype shared template or AI operations.

### W04 focused and HTTP checks

Added `../src/test/java/com/studypal/TeachingAssignmentMySqlChecks.java`, `src/test/java/com/studypal/web/controller/assignment/AssignmentControllerChecks.java`, and `src/test/java/com/studypal/web/bootstrap/AssignmentHttpChecks.java`.

`AssignmentControllerChecks`, `TeachingAssignmentMySqlChecks`, and `AssignmentHttpChecks` passed. The HTTP suite ran the packaged WAR on Tomcat 10.1.61 and MySQL 8.0.45. It checked lecturer and assistant draft operations, publication and revision, terminal cancellation, all four feedback target statuses, author changes, read-only historical states, and account and role changes. Security checks exercised missing and invalid CSRF, duplicate and overflowed IDs, mismatched feedback parents, attempted author injection, a disabled session, unauthorized roles, output escaping, direct JSP rejection, and rejection of legacy templates and progress mutation routes. The App/JDBC check additionally verifies exact-deadline completion, UTC completion mapping, current and historical roster separation, feedback timestamps, and disabled active-enrollment counting.

### W04 MySQL and concurrency results

The existing Application service and policy suites passed on separate disposable schemas. All 19 Application concurrency scenarios passed, including assignment publication versus enrollment changes, archive and cancellation versus writes, assistant revocation, and lecturer reassignment versus feedback. Administrator rediscovery, seven P01/P02 ordered outcomes, six login-identifier races, and the disabled-student reinstatement race also passed. The existing publication rollback check passed.

Both W04 fixture databases ended with zero published active-roster gaps, draft progress rows, duplicate pairs, progress outside an enrollment, invalid completion timestamps, and orphaned or invalid feedback. Each retained its five private learning steps and 11 cancelled-assignment progress records. Verification used a separate loopback server and fresh schemas.

### W01 and core regression results

`WebInfrastructureChecks` and `WebHttpChecks` passed. The Domain and error checks, Application access and business checks, JDBC transaction and MySQL repository checks, password checks, AI mock HTTP checks, deployment configuration checks, and initial administrator checks passed.

### W02 regression results

`LoginAttemptsChecks`, `AccountWebChecks`, and `AccountDirectoryMySqlChecks` passed. Jasper also compiled the six W02 views and the public landing page with zero errors.

### W03 regression results

`CourseControllerChecks`, `CourseWorkspaceMySqlChecks`, and `CourseHttpChecks` passed. Jasper compiled all seven W03 JSPs with zero errors. The WAR-owned Connector/J cleanup thread stopped after container shutdown in the W03 HTTP check.

### W04 visual comparison

Chrome 158.0.8127.37 captured 17 deployed screens and two static fixtures derived from the original MainTasks and Task Detail JSP markup, each at 1440 and 390 CSS pixels. Review covered assignment lists and the course picker, detail actions, draft creation and editing, published revision, the current and historical student rosters, feedback creation and editing, cancelled records, archived feedback, and assistant and student views. The current views reused the original typography, palette, cards, panels, badges, form controls, progress track, icons, shadows, and stacking breakpoints. All 34 deployed captures fit their viewports. At 1440 the sidebar is fixed, and at 390 the navigation and panels stack with no measured horizontal overflow. Chrome opened and dismissed the existing confirmation dialogs for publication, cancellation, and draft deletion. The captured routes had no observed CSP blocks or page exceptions.

Intentional presentation changes include the course-specific header and picker, explicit lifecycle groups and badges, a read-only course field on draft forms, the localized native date-time control with the stated timezone, and the additional historical rows and feedback panels. Formal completion uses one aggregate progress bar. Student rows display formal status and relevant completion or blocker details. Prototype per-step percentages, shared step summaries, CSV and email controls are retired. The original shared classes remain available. New views use small inline wrapping and width rules for long titles, descriptions, timestamps, and action groups. Static data and the new workflows limit direct pixel comparison.

The W04 desktop and narrow screenshots and viewport measurements were local verification artifacts.

### W04 CSS and JavaScript verification

Both CSS files match W01 byte for byte. The W04 hash of `app.js` matches W03. W04 added no JavaScript asset. Retiring the three legacy pages also retired their inline code and Flatpickr entry points. W04 uses the native deadline field and the existing `data-confirm` handler with CSP intact.

| File | SHA-256 |
| --- | --- |
| `assets/css/style.css` | `D905BDF7EB894A2D8D30DE24F447F3CB145B82DAACBCD4BF3F8F885CC6893000` |
| `assets/css/workspace.css` | `50879F6541F9CC31837E1C3D44960E455551696BD71AF931E4FE82DE7FA48874` |
| `assets/js/app.js` | `728093A710DA81D0E4896123771E1E5E14857C557917C3A946C6CFF79AA2C203` |

### W04 Maven WAR build

Microsoft OpenJDK 21.0.8 built `../target/studypal.war` with `mvn -o -B clean package` on the actual working tree. The deployment and WAR audit passed. The WAR included the documented sample configuration and excluded credentials, real local configuration, test-only tooling, probes, and the retired teaching JSPs.

### W04 JSP compilation results

Tomcat Jasper 10.1.61 compiled all five W04 JSPs and their static fragments with zero errors. See `../build/w04/jasper-w04.log`.

### Remaining quarantined JSP diagnostics

Jasper translated ten quarantined JSPs in a separate run. The Java 21 diagnostic pass reported 139 errors across nine JSPs, including 118 unresolved symbols, 16 deleted service-package references, and five incompatible types. The remaining pages are `admin-overview.jsp`, `lecturer-home.jsp`, `student-home.jsp`, `states.jsp`, `study-statistics.jsp`, `sub-tasks.jsp`, and `task-detail.jsp`, plus `study-statistics.jsp`, `sub-task-list.jsp`, and `task-detail.jsp` under `WEB-INF/jsp/`. `states.jsp` compiles and remains quarantined. See `../build/w04/jasper-quarantined/javac.log`.

### Readiness for W05

The protected assignment, course, and identity routes provide W05 entry points. W05 can integrate owner-only formal progress, private LearningSteps, and opt-in AI suggestions using the existing services and layouts.

## W05 student learning and AI planning

All routes are relative to the WAR context. W05 uses the existing request Actor and application wiring. The student dashboard, learning workspace, and teaching workspace are available under their own routes. A student with a teaching appointment can open Teaching Assignments from an appointed course and return via Student Dashboard without switching account roles. W02's student sidebar and approved sign-in return targets, W03's course detail, and W04's assignment list and detail link to the student workflows.

| New controller | Routes | Protected JSP views |
| --- | --- | --- |
| `web/controller/analytics/StudentDashboardServlet` | GET `/student` and `/student/progress` | `analytics/student-dashboard.jsp` and `analytics/student-progress.jsp` |
| `web/controller/assignment/StudentAssignmentServlet` | GET `/learning`, optionally filtered by `courseId`, and GET `/learning/detail` using `assignmentId` | `learning/list.jsp` and `learning/detail.jsp` |
| `web/controller/assignment/StudentProgressServlet` | GET and POST `/learning/progress`. POST `/learning/progress/notes`. | `learning/progress.jsp` and the private notes panel in `learning/detail.jsp` |
| `web/controller/assignment/LearningStepServlet` | GET and POST `/learning/steps/new` and `/learning/steps/edit`. POST `/learning/steps/status` and `/learning/steps/delete`. | `learning/step-form.jsp` and step panels in `learning/detail.jsp` |
| `web/controller/assignment/LearningPlanningServlet` | POST `/learning/plan/generate`, GET `/learning/plan/review`, POST `/learning/plan/accept` and `/learning/plan/cancel` | `learning/review.jsp`, with request and error states on `learning/detail.jsp` |

### W05 files and navigation

- `web/controller/assignment/StudentLearningPages.java` prepares student-only presentation models. `SuggestionReview.java` manages a bounded authenticated session review. The other five new Java files in Web are the mapped controllers listed above.
- `WEB-INF/views/analytics/` adds two JSPs and `course-progress.jspf`, `status-chart.jspf`, and `totals.jspf`. `WEB-INF/views/learning/` adds five JSPs and `assignment-heading.jspf`, `assignment-rows.jspf`, `end.jspf`, `review-fields.jspf`, `status.jspf`, `step-card.jspf`, `step-fields.jspf`, and `theme.jspf`.
- Web integration updates `WEB-INF/web.xml`, `AuthenticationServlet.java`, `ApplicationBootstrap.java`, `account/personal-start.jspf`, `fragments/student-sidebar.jspf`, `fragments/lecturer-sidebar.jspf`, `course/detail.jsp`, `assignment/list.jsp`, and `assignment/detail.jsp`. The existing W04 feedback content fragment is shared by the student's own learning detail. `assets/js/app.js` adds loading and duplicate-click handling for W05 planning forms.
- Tests add `StudentLearningControllerChecks.java`, `StudentLearningHttpChecks.java`, and `StudentLearningMySqlChecks.java` in the existing test packages. `ApplicationMySqlFixture.java` passes its existing deterministic clock into analytics.

### W05 dashboard, progress, and historical access

The dashboard and Study Statistics use active enrollments in active courses and published assignments. Course counts include an active enrollment with zero assignments, and rates show 0% when the denominator is zero. The focus and upcoming-deadline lists use the owner's formal status. The progress overview shows all four statuses and distinguishes outstanding overdue work from completed late work. Completion and course totals come from formal `AssignmentProgress`. The private steps panel shows its own completed count and bar.

Personal assignment reads use `AssignmentId` and current or retained `AssignmentProgressId`. The student can mark work in progress, report a blocker with an optional reason, complete directly, or reopen completed work for correction. Application takes the completion time from its clock, keeps it on repeated completion, clears it on reopening or reporting a blocker, and clears the blocker reason when leaving `BLOCKED`. The interface identifies when a blocker is visible to authorized teaching staff and gives private assignment notes a separate panel. Deadlines and completion use the W03 and W04 Asia/Singapore convention. The DB-19 comparison runs server-side against the current deadline, so equality is on time and an extension can change the displayed result.

The History area keeps the owner's formal progress, private notes, private steps, and P02 feedback after withdrawal, removal, course archiving, or cancellation. Detail pages identify the applicable states and omit mutation and AI controls. Disabled sessions cannot read history. Authorized feedback uses the existing W04 projection for author, content, and timestamps. Staff reports continue to use their separate safe projections.

### W05 private steps

Students can add a step, change its title, description, or private notes, schedule either endpoint, mark it in progress or blocked, complete it, reopen it, or delete it in any state. The optional time inputs accept Singapore local date-times and Application applies storage precision and existing range checks. An unchanged field displayed at browser millisecond precision retains any existing finer precision. Combined detail edits save in one transaction. The immutable step parent is verified by Application on updates and deletion. Step changes leave formal assignment progress independent.

### W05 AI suggestions, privacy, and review state

An explicit, CSRF-protected POST requests suggestions. `LearningPlanningService` validates the account and learning state, captures the assignment title and description, releases the transaction, and invokes the existing `LearningPlanner`. The provider receives only that assignment content plus the integration's fixed prompt and model configuration. The student identity, notes, blocker reasons, private steps, feedback, and other records are excluded. The existing HTTP client keeps its configured connection and request timeouts. An unavailable, invalid, or timed-out provider response gives a fixed message and the manual step form remains available. Generation does not retry automatically.

A successful generation redirects to an authenticated GET review. The student starts with unchecked suggestions, may edit the title and description of selected rows, and may cancel by POST. Each session retains at most one review with up to five suggestions and a random opaque confirmation token bound to the owner's progress ID. At maximum validated lengths this is about 324 KiB of UTF-8 text before Java object overhead. The review expires after ten minutes, is cleared on access after expiry, is replaced on later successful generation, and is removed on cancel, confirmation, or session end. The current configuration uses 30 minutes of idle session expiration. The review retains no credentials or other private record fields. Generation limits each session to one in-flight request and a ten-second interval between request starts. A four-slot semaphore bounds simultaneous provider requests per servlet instance.

Confirmation validates the choices and edits as ordinary untrusted input, atomically consumes the review token in the session, and calls `LearningStepService.acceptSuggestions` in a new transaction. Application revalidates all learning write conditions and inserts selected steps as unscheduled `NOT_STARTED` records. Successful confirmation redirects to assignment detail. Validation errors before token consumption allow the original review to be corrected. If the write fails after consumption, the student can request a new review. A duplicate confirmation has no second effect. Separate intentional reviews can produce similar steps.

### W05 changes below Web

- `AssignmentProgressService.learningRecord` returns the authorized owner's assignment metadata, formal progress, private notes, and lifecycle context together. `AssignmentRecords.personalRecord` reuses owner access and rejects drafts before returning this read model. Web uses the `writable` flag to present actions. Every mutation still runs the existing Application guards and lock order.
- `LearningStepService` adds combined create and edit operations and parent-scoped edit, transition, and delete entry points. The new form saves title, description, schedule, and notes as one transaction using existing validation, identity, and locking. Existing callers keep their original service operations.
- `AnalyticsService.studentDashboard` and `studentLearningRecords` authorize student-only projections. `CourseQueries.findCurrentStudentCourseProgress` reuses the existing course progress query with an active-course filter. `StudentAssignmentQueries.findLearningRecords` and `JdbcStudentAssignmentQueries` return non-draft rows rooted in the owner's formal progress, with the course, assignment, and enrollment states needed to label current work and history. The previous contracts and callers retain their original scopes.
- `AssignmentProgress.isOverdue` shares the existing strict deadline comparison with the student read projection. The Domain state machine, database schema, 28 approved decisions, provider contract, P02 feedback, and Connector/J shutdown implementation are preserved.

### W05 retired student routes

Removed `student-home.jsp`, `sub-tasks.jsp`, `task-detail.jsp`, and `study-statistics.jsp` from the Web root plus `WEB-INF/jsp/sub-task-list.jsp`, `WEB-INF/jsp/task-detail.jsp`, and `WEB-INF/jsp/study-statistics.jsp`. Their legacy MainTask, SubTask, shared template, `AssignmentStep`, personal task, and timer or `StudySession` operations have no replacement write paths. The former GET-time task backfill and any implicit AI persistence are retired. Isolated visual fixtures use the original JSP markup with static data.

### W05 security and focused checks

The existing filters enforce session revalidation, secure cookie behavior, CSRF, UTF-8, security headers and CSP. Controllers parse body-only writes through `RequestParameters`. JSP attributes and text escape user, assignment, feedback, and model output. The W05 JavaScript displays fixed status text and sends no provider requests. Successful writes use HTTP 303. Direct JSP routes remain unavailable and write-only routes reject GET.

### W05 MySQL integration and concurrency results

### W05 existing core and Web results

The Domain and error, Application access and business, JDBC transaction and MySQL repository, password security, deterministic AI HTTP, deployment configuration, initial administrator, and W01 Web infrastructure and deployed HTTP checks passed.

### W02 regression results on W05

`LoginAttemptsChecks`, `AccountWebChecks`, and `AccountDirectoryMySqlChecks` passed. Jasper compiled six protected W02 JSPs and the public landing page with zero errors.

### W03 regression results on W05

`CourseControllerChecks`, `CourseWorkspaceMySqlChecks`, and `CourseHttpChecks` passed. Jasper compiled seven W03 JSPs with zero errors. The W03 deployed check verified the WAR-owned Connector/J cleanup thread stopped on shutdown.

### W04 regression results on W05

`AssignmentControllerChecks`, `TeachingAssignmentMySqlChecks`, and `AssignmentHttpChecks` passed. Jasper compiled five W04 JSPs with zero errors.

### W05 Maven WAR build and audit

The actual working tree built successfully with Microsoft OpenJDK 21.0.8 and `mvn -o -B clean package`. The WAR contains the documented configuration example and excludes real local configuration, credentials, tests, probe servlets, and the retired student JSPs.

### W05 JSP compilation results

Tomcat Jasper 10.1.61 compiled seven W05 JSPs and their included fragments with zero errors. See `../build/w05/jasper-w05.log`.

### Remaining quarantined JSP diagnostics after W05

Jasper translated `admin-overview.jsp`, `lecturer-home.jsp`, and `states.jsp` separately. Java 21 reported 15 errors across the two obsolete dashboards. `admin-overview.jsp` has one deleted service-package import and two unresolved symbols. `lecturer-home.jsp` has two deleted service-package imports and ten unresolved symbols. `states.jsp` compiles and remains quarantined. See `../build/w05/jasper-quarantined/javac.log`.

### W05 CSS and JavaScript verification

Both distributed stylesheets match the W01 hashes byte for byte. W05 reuses the original student theme, form and card components, dashboard bars, mascot, and W02 through W04 shell. A learning-only fragment restores the original heading size and hover treatments, preserves line breaks in plain text, and constrains controls and grid tracks at the existing 960 px breakpoint. `app.js` only adds loading text and temporary submit-button disabling for the two marked planning forms. It restores those controls on browser back navigation. Removing the old student JSPs also removes their inline prototype scripts. Planner authorization and duplicate-submission handling work without JavaScript.

| File | SHA-256 |
| --- | --- |
| `assets/css/style.css` | `D905BDF7EB894A2D8D30DE24F447F3CB145B82DAACBCD4BF3F8F885CC6893000` |
| `assets/css/workspace.css` | `50879F6541F9CC31837E1C3D44960E455551696BD71AF931E4FE82DE7FA48874` |
| `assets/js/app.js` | `ADE51A2F16B53938C4AF91F2E3F83B7A58A4F3E521AEECD156387925A5BA139F` |

### W05 desktop and narrow-width visual comparison

Chrome 158.0.8127.37 captured 14 deployed states and four original markup fixtures at both 1440 and 390 CSS pixels, for 36 screenshots. The deployed review included the dashboard, Study Statistics, assignment cards and history, progress and blocker form, private notes, learning step creation and editing, owner feedback, archived and cancelled history, and AI request, loading, review, and failure states. A dispatched submit event held the live loading state for screenshots. Real form submissions to the loopback mock produced the review and failure pages. No CSP blocks or JavaScript exceptions were observed.

The comparison shows the original palette, paper texture, typography, student navigation and mascot, warm cards, chart colors and progress fills, badges, and form styling. On the deployed pages the desktop sidebar is fixed and the narrow sidebar and panels stack. Every deployed capture fits its viewport. The original markup fixtures keep their fixed sidebar in this desktop Chrome narrow emulation and show horizontal clipping. The browser's locale supplies the date-time input format and the form labels identify Asia/Singapore.

The dashboard keeps its original card and panel layout. The retired Study Time tile becomes Blocked Tasks, the formal status chart adds Blocked, the profile card drops the prototype Session flow, and the welcome and quick-action copy is shortened. Study Statistics places formal course progress, the status chart, and published assignment cards in a stack. My Tasks groups current assignments and read-only history, with a course filter available from course detail. The former shared subtask editor moves to private step forms on assignment detail. Task Detail retains the heading, three summary cards, and panel grid. It adds formal status and exact timestamps, a distinct blocker form, private notes and steps, feedback, and the optional AI controls. Prototype per-step percentage estimates give way to formal state labels and a separate private step completion bar. These content and layout changes are visible in the comparison.

. Individual screenshots and review sheets are under `../build/w05/visual`.

### Readiness for W06

W05's protected student routes, personal history, and optional AI review are available for W06 integration. The two original quarantined dashboard JSPs and the status reference remain separate from the deployed controller views. The approved business rules, database schema, and W01–W04 route behavior remain the baseline for W06.

## W06 final integration

The administrator dashboard at `/admin` now displays account totals by role and status, course totals by lifecycle, published assignments across current and historical courses, and enrollment records. The active-enrollment row counts records marked active across all courses, including archived courses. One student can contribute a separate record in each course. The sidebar retains Dashboard, User Management, Major Management, Course Management, and the existing personal account controls. The standalone overview is retired.

The lecturer dashboard at `/lecturer` reuses the original sidebar, mascot, hero, three statistic cards, assignment cards and progress tracks, course rows, and teaching actions. It counts active courses assigned to the signed-in lecturer and published assignments in those courses. Completion is completed formal progress divided by active enrollment records, with 0% for an empty roster. An active enrollment remains in scope when its account is disabled. Reassignment changes the current dashboard scope immediately and preserves assignment authorship. Archived courses and cancelled records remain accessible through their established history views. Deadlines show Singapore time. The course rows use the stored academic year and term.

The lecturer dashboard links to the existing course and assignment workflows. The assignment detail handles publication and lifecycle actions. Formal progress links lead to the authorized roster and feedback. Students with an assistant appointment can move between the course's teaching workspace and Student Dashboard. Course details continue to provide the appointment entry point. A teaching report or feedback page can link back through the filtered teaching-course directory when its presentation model has no CourseId.

The old `states.jsp` demonstration was already staged for deletion when W06 began. Its warning and success classes are reused for actual validation, conflict, success, and optional AI responses. Browser requests receive a protected error view with the typed HTTP status and fixed public message. Other clients can receive plain text. A successful POST stores its destination in the session for a single matching GET. The existing `saved=true` redirect URLs are retained and only the stored success renders a notification.

### File changes and frozen layers

| Area | Files and disposition |
| --- | --- |
| Added | `application/course/query/LecturerDashboard.java`, `web/controller/analytics/LecturerDashboardServlet.java`, `WEB-INF/views/analytics/lecturer-dashboard.jsp`, `WEB-INF/views/error/request.jsp` |
| Administrative read model | `AdministrativeDashboardStatistics.java` and `JdbcAdministrativeDashboardQueries.java` extend the existing inventory with account and course status, published assignments, and enrollment totals. The older totals used by W02 and W03 remain available. |
| Lecturer read model | `AnalyticsService.java`, `CourseQueries.java`, and `JdbcCourseQueries.java` add one authorized read and one prepared aggregate query. The query selects current teaching responsibility and formal progress in a single statement and returns course and assignment summaries only. Existing history and roster queries retain their contracts. |
| Web | `web.xml`, account login and mutation controllers, the assignment and learning mutation controllers and helpers, the course mutation controllers and helper, `MajorAdministrationServlet.java`, `WebViews.java`, and `ErrorHandlingFilter.java` wire the dashboard, protected errors, and redirect notifications. |
| Views and assets | `index.jsp`, account dashboard and shell views, login, admin users and major views, role sidebar fragments, `feedback.jspf`, assignment screens and affected student labels. `app.js` removes four handlers with zero remaining production consumers (prototype message interception, time-range check, form toggle and prefilling). Its confirmation and planner form handlers remain in use. |
| Deleted in W06 | `admin-overview.jsp`, `lecturer-home.jsp`, and `com.studypal.util.DBUtils`. The two dashboard replacements rendered from a packaged WAR before removal. Searches of production, tests, configuration, and reflective references found only DBUtils' self-reference. Application bootstrap already wires the external configuration and JDBC transaction infrastructure. |
| Earlier deletions retained | The staged deletions of the five legacy Java types (`AdminService`, `AuthService`, `CourseService`, `TaskService`, `UserAccountRow`) and the earlier retired JSPs predate W06. The production sources and WAR omit the legacy package. The current namespaced Application services and operator-only bootstrap remain in the WAR. |
| Verification and documentation | `JdbcRepositoryMySqlChecks.java`, `AssignmentHttpChecks.java`, `AccountWebChecks.java`, `README.md`, and this document. |

The frozen-layer changes are limited to the two dashboard read contracts and their adapters. There are no W06 Domain, schema, transaction, lock-order, service-count, or dependency changes.

Exact W06 file groups, relative to their source roots

- Java under `src/main/java/com/studypal/`: `application/account/query/AdministrativeDashboardStatistics.java`, `application/analytics/AnalyticsService.java`, `application/course/query/CourseQueries.java`, `infrastructure/persistence/jdbc/account/JdbcAdministrativeDashboardQueries.java`, and `infrastructure/persistence/jdbc/course/JdbcCourseQueries.java`.
- Web under `src/main/java/com/studypal/web/`: `controller/WebViews.java`, `controller/account/{AdminAccountsServlet,AuthenticationServlet,PersonalAccountServlet}.java`, `controller/assignment/{AssignmentFeedbackServlet,AssignmentPages,AssignmentServlet,LearningPlanningServlet,LearningStepServlet,StudentAssignmentServlet,StudentLearningPages,StudentProgressServlet}.java`, `controller/course/{CoursePages,CourseServlet,InvitationServlet,MembershipServlet}.java`, `controller/major/MajorAdministrationServlet.java`, and `filter/ErrorHandlingFilter.java`.
- Under `src/main/webapp/`: `index.jsp`, `assets/js/app.js`, and `WEB-INF/web.xml`. Under `WEB-INF/views/`: `account/{admin-home.jsp,admin-users.jsp,edit-account.jspf,login.jsp,personal-start.jspf}`, `analytics/{student-dashboard.jsp,totals.jspf}`, `assignment/{detail,feedback,form,list}.jsp`, `fragments/{admin-sidebar,feedback,lecturer-sidebar,student-sidebar}.jspf`, `learning/assignment-rows.jspf`, and `major/admin-majors.jsp`.
- The added, deleted, test, and documentation paths are in the file table above.

### Final route inventory

Paths are relative to the WAR context. All routes except the public rows require a current active session. Each listed POST, including sign-in and sign-out, requires CSRF. GET and its normal Servlet HEAD handling do not require CSRF and do not perform business mutations. Successful writes generally return a context-relative 303. Validation and business conflicts render the indicated form or the protected error response with their original status.

| Method | Route | Controller or static resource | Authorization | View or success destination |
| --- | --- | --- | --- | --- |
| GET | `/`, `/index.jsp` | Welcome file | Public | `index.jsp` |
| GET | `/assets/css/style.css`, `/assets/css/workspace.css`, `/assets/js/app.js` | Tomcat static servlet | Public, exact paths | Asset bytes |
| GET, POST | `/login` | AuthenticationServlet | Public. POST verifies credentials and active status | `account/login`; approved starting page or role-compatible return target |
| POST | `/logout` | AuthenticationServlet | Session owner | `/` |
| GET, POST | `/account/profile`, `/account/password` | PersonalAccountServlet | Own account. Password change verifies current password | `account/profile` or `account/password`; same route after a successful change |
| GET | `/admin` | AdminAccountsServlet | Administrator | `account/admin-home` |
| GET | `/admin/users` | AdminAccountsServlet | Administrator | `account/admin-users` |
| GET, POST | `/admin/users/new`, `/admin/users/edit` | AdminAccountsServlet | Administrator; P01 field scope | `account/admin-users`; directory or edit route |
| POST | `/admin/users/status` | AdminAccountsServlet | Administrator; continuity and active-course constraints | `/admin/users/edit` |
| GET, POST | `/admin/majors` | MajorAdministrationServlet | Administrator; referenced-major protection | `major/admin-majors`; same route after a successful change |
| GET | `/lecturer` | LecturerDashboardServlet | Lecturer; current active responsibility | `analytics/lecturer-dashboard` |
| GET | `/student`, `/student/progress` | StudentDashboardServlet | Student; own records | `analytics/student-dashboard`, `analytics/student-progress` |
| GET | `/courses`, `/courses/detail` | CourseServlet | Administrator or authorized course relationship | `course/workspace-courses`, `course/student-courses`, or `course/detail` |
| GET, POST | `/courses/new` | CourseServlet | Administrator or lecturer creating their own course | Directory with form; `/courses/detail` |
| GET, POST | `/courses/edit`, `/courses/transfer` | CourseServlet | Administrator or current lecturer for edits; administrator for transfer; active course required | `course/form`; `/courses/detail` |
| POST | `/courses/archive` | CourseServlet | Current responsible lecturer; active course | `/courses/detail` |
| GET, POST | `/courses/invitation` | InvitationServlet | Current responsible lecturer; updates require active course | `course/invitation`; same route after a successful change |
| GET | `/courses/members` | MembershipServlet | Administrator or current lecturer; current assistant may see the active enrollment roster | `course/members` |
| GET | `/courses/assistants` | MembershipServlet | Current responsible lecturer; active course | `course/assistants` |
| POST | `/courses/membership` | MembershipServlet | Student joining or withdrawing on their own behalf; current responsible lecturer for roster changes | `/courses/detail` or scoped `/courses/members` |
| GET | `/assignments`, `/assignments/detail` | AssignmentServlet | Current staff or authorized student; assignment visibility applies | `assignment/list` or `assignment/detail` |
| GET, POST | `/assignments/new`, `/assignments/edit` | AssignmentServlet | Current lecturer or eligible assistant, with draft ownership for assistant edits | `assignment/form`; `/assignments/detail` |
| POST | `/assignments/delete` | AssignmentServlet | Current lecturer or owner assistant; editable draft | `/assignments` |
| POST | `/assignments/publish`, `/assignments/cancel` | AssignmentServlet | Current lecturer and applicable assignment/course state | `/assignments/detail` |
| GET, POST | `/assignments/revise` | AssignmentServlet | Current lecturer; published work in an active course | `assignment/form`; `/assignments/detail` |
| GET | `/assignments/progress` | TeachingProgressServlet | Current lecturer or entitled assistant; historical scope applies | `assignment/progress` |
| GET, POST | `/assignments/feedback`, `/assignments/feedback/edit` | AssignmentFeedbackServlet | Authorized teaching scope; edits require authorship and writable scope | `assignment/feedback`; `/assignments/feedback` |
| POST | `/assignments/feedback/delete` | AssignmentFeedbackServlet | Current authorized author; writable scope | `/assignments/feedback` |
| GET | `/learning`, `/learning/detail` | StudentAssignmentServlet | Student; own current or retained record | `learning/list` or `learning/detail` |
| GET, POST | `/learning/progress` | StudentProgressServlet | Student; own writable record | `learning/progress`; `/learning/detail` |
| POST | `/learning/progress/notes` | StudentProgressServlet | Student; own writable record | `/learning/detail` |
| GET, POST | `/learning/steps/new`, `/learning/steps/edit` | LearningStepServlet | Student; own writable record and step | `learning/step-form`; `/learning/detail` |
| POST | `/learning/steps/status`, `/learning/steps/delete` | LearningStepServlet | Student; own writable record and step | `/learning/detail` |
| POST | `/learning/plan/generate` | LearningPlanningServlet | Student; own writable record and provider availability | `/learning/plan/review`; styled learning detail on failure |
| GET | `/learning/plan/review` | LearningPlanningServlet | Student; matching session review and authorized assignment | `learning/review` |
| POST | `/learning/plan/accept`, `/learning/plan/cancel` | LearningPlanningServlet | Student; own matching pending review and current authorization | `/learning/detail` |

### Security and deployment review

The production registration, password reset, shared-template, prototype, and direct protected JSP paths have no legacy handler. Authentication revalidates the account and rejects disabled sessions before CSRF and controller dispatch. Session tracking is cookie-only. Session and CSRF identifiers stay out of links and redirects. The controller audit found no production repository, SQL, JDBC, business transaction, lock, or password-hashing calls in Web controllers. Lifecycle and authorization remain in Application. View-only control rendering uses authorized read models. User text and AI suggestions are rendered through escaped HTML or value properties. Privileged views expose neither password hashes nor private student notes or learning steps. The WAR includes the external configuration template and runtime libraries. The direct archive scan and deployment configuration check cover protected settings and test tooling.

At W06, credential-failure paths used different amounts of password verification work and prior sessions survived a password change. W07 addressed both behaviors. Production infrastructure remains subject to host-specific verification. Keep the [P03 existing database preflight](PERSISTENCE_CONTRACTS.md#migrating-an-existing-account-schema).

### W06 build, Jasper, and WAR audit

The final working tree built with Microsoft OpenJDK 21.0.8 using `mvn -B clean package dependency:build-classpath '-Dmdep.outputFile=target/web-test-classpath.txt'`. Maven compiled 167 production and 29 test source files and packaged `target/studypal.war`. Jasper 10.1.61 compiled all 28 JSPs, including 36 reachable static fragments, to a fresh output directory. It reported zero translation or generated Java compilation errors. The WAR entry audit found 405 entries and zero quarantined or obsolete JSPs, legacy service classes, test probes, or private configuration files. The included properties example had empty credential fields. The optional AI HTTP fixtures use a synthetic credential. The deployed course HTTP check observed the WAR-owned Connector/J cleanup thread stop during Tomcat shutdown.

| Asset | SHA-256 |
| --- | --- |
| `assets/css/style.css` | `D905BDF7EB894A2D8D30DE24F447F3CB145B82DAACBCD4BF3F8F885CC6893000` |
| `assets/css/workspace.css` | `50879F6541F9CC31837E1C3D44960E455551696BD71AF931E4FE82DE7FA48874` |
| `assets/js/app.js` | `B787776CB3DD887861887671019F10AD893B0895F6B9A456C200EBF18C2266D6` |

### W06 executable regression and role workflows

All 27 executable checks passed with MySQL 8.0.45 fixtures isolated by schema, deployed HTTP tests against the packaged WAR, and a deterministic loopback AI provider. The suite covered Domain and typed errors, Application access and business rules, JDBC transactions and repositories, password security, external configuration, administrator bootstrap, login identifier uniqueness, and W01–W06 Web behavior. The Application suite passed all 19 concurrency scenarios and administrator rediscovery after re-enablement. The policy checks passed seven P01/P02 ordered outcomes, six P03 login-identifier races, and the disabled-student reinstatement race for P04.

| Workflow | Verified from the packaged WAR |
| --- | --- |
| Administrator | Login, system metrics, user directory, account creation and editing, disable/re-enable, major management, authorized course administration, reassignment, personal account updates and sign-out. |
| Lecturer | Login and current-scope dashboard, invitation and roster operations, assistant appointments, draft and publish, revise, cancel, formal progress, feedback and historical access. Dashboard follows reassignment and correctly includes disabled active enrollees. |
| Student | Login and dashboard, invite enrollment, course and assignment navigation, formal progress and blockers, private notes and scheduled steps, own feedback and history, AI review and explicit acceptance, manual steps during an outage and sign-out. |
| Teaching assistant | Student sign-in and dashboard access, course teaching navigation, own draft editing, formal progress and feedback, rejection of publication and cancellation, and immediate revocation of teaching authority. |

### W06 database invariants

### W06 desktop and narrow visual review

Chrome 158.0.8127.37 captured 55 deployed views or states at both 1440 and 390 CSS pixels, plus four original markup fixtures at both widths. The checks include all 28 production JSPs, each dashboard, the teaching assistant workspace, account and course forms, assignment and roster views, learning history, optional AI review and failure, and actual validation, conflict, success, and empty states. Chrome checked 152 role-specific navigation targets across both browser runs. Measured horizontal overflow, blocked CSP requests, and uncaught JavaScript exceptions were zero. Workspace sidebars used the original fixed desktop appearance and narrow stacked layout.

The original and final administrator dashboards share the hero, four cards, two-panel composition, sidebar and mascot. The consolidated metrics use the original rows and badges, with working links in the administration panel. The lecturer retains the hero, three-column desktop statistics, assignment cards and progress bars, course rows and teaching actions. The added progress and feedback controls increase the card height and use the existing secondary button. Live fixture counts and assignment dates differ from the static examples. The student and assistant layouts use their earlier W04–W05 components. Retired navigation items and fabricated semester badges were removed. Student and assistant paths use scoped assignment labels and available destinations.

The landing page links to existing content, wraps the feature cards into two columns on narrow screens, and permits scrolling to reach them. Sign-in and landing wording reflects assignments and private learning steps. Shared form results use the prototype warm warning and success borders. Protected errors use the same class set with the existing action button. The account editor's separator uses an HTML entity to render the intended glyph through Jasper. The stylesheet hashes match W01. The visual comparisons use original markup fixtures and W02–W05 screenshots. A separate W01 screenshot set was unavailable in the workspace.

## W07 release verification

The release used Java 21.0.8, Maven 3.9.16, MySQL 8.0.45, and Tomcat 10.1.61. The working tree and a separate source-only export built with `mvn -B clean package`. The source-only build had no private configuration or prebuilt application classes. Separate disposable schemas exercised fresh setup, demo fixtures, operator bootstrap logic, and the P03 migration. The migration stopped on a seeded cross-account collision involving a disabled account. The clean rehearsal backfilled one reservation for a same-account username and email and returned zero missing and unmatched reservations.

### Authentication timing

Measured `AuthenticationService` with real JDBC lookups against the disposable MySQL server and one warm JVM. Each path ran 35 warm-up calls and 120 recorded calls in seeded, shuffled triplets using the same valid-format wrong password. Measurements include the lookup and the verification. The HTTP throttle, TLS, and network clients were outside this benchmark.

| Credential-failure path | p10 | Median | p90 |
| --- | ---: | ---: | ---: |
| Active account, wrong password | 60.06 ms | 72.99 ms | 96.82 ms |
| Unknown identifier | 58.52 ms | 72.88 ms | 95.54 ms |
| Disabled account | 60.91 ms | 75.13 ms | 99.60 ms |

The measured ranges overlap on this installation. Database caching, accepted legacy cost profiles, malformed input, JVM scheduling, network latency, and success-only revalidation remain sources of variation. [Password and session details](PASSWORD_SECURITY_AND_AI.md#login-timing-and-authenticated-sessions)

### Credential-change sessions

The account checks exercised a second browser signed in before password replacement, a stale request carrying its previously valid CSRF token, a new login after replacement, and disablement. The MySQL check also verified an in-progress login during credential replacement and a race between two password changes. Revalidation admitted the old credential before the winner committed and rejected it afterward. The old password failed after replacement and the new password authenticated.

### Local HTTPS and proxy

The packaged WAR passed direct Tomcat TLS and TLS termination through a loopback HTTPS proxy. The proxy overwrote client IP metadata, and spoofed forwarding headers could neither authorize insecure HTTP nor bypass the per-source throttle. Checks covered Secure and HttpOnly cookies, SameSite=Lax cross-site Chrome behavior, cookie-only tracking, identifier and CSRF rotation, context-relative 303s and links, static assets, CSP, response headers, and no-store on sensitive responses. Tomcat started with no AI settings and shut down with the WAR-owned Connector/J cleanup thread stopped. The local proxy supplied HSTS. Production certificates, network access rules, and the deployment's own proxy and logging remain to be verified. [Deployment configuration](DEPLOYMENT_CONFIGURATION.md#https-and-reverse-proxy)

### Architecture and configuration

The audit found the eleven Application services and preserved the approved layer and transaction boundaries. Controllers call Application services and query facades. The composition root wires JDBC through one transaction manager. The production JSPs contain no SQL or service calls, and the JavaScript handles presentation. The retired registration, reset, shared-template, and prototype routes are absent. The Git index, release inputs and WAR passed the redacted credential checks. Local settings are ignored and the packaged template has empty credential fields. The earlier artifact and Git credential findings remain in the deployment notes. [Credential history](DEPLOYMENT_CONFIGURATION.md#git-and-earlier-artifact-audit)

### Regression and MySQL invariants

All 27 executable Java checks passed, including the existing real-MySQL concurrency groups. Coverage includes current and historical role restrictions, identifier tampering, CSRF, output escaping, safe errors, private student records, and scoped AI suggestion review and acceptance using a deterministic loopback provider. Twelve invariant queries returned zero violations in each of 11 affected schemas. The checks covered identifier reservations, administrator continuity, account profiles, membership exclusivity, lecturer eligibility, assignment progress coverage and uniqueness, historical enrollment links, and the integrity of formal progress, private steps, and feedback. The HTTP schema retained the intended accepted steps and notes and excluded discarded or rejected steps.

### Visual verification

Chrome ran the 1440- and 390-pixel checks for all four roles, forms, navigation, error and success indicators, and narrow layouts. The sweep captured 110 application screenshots and eight historical reference renders and performed 152 role-specific link checks. The viewport and browser error checks passed. The dashboards, assistant workspace, password form, and validation messages retained their layout and styling. Synthetic dates and animation frames varied across captures. Both original CSS files match their W01 SHA-256 hashes. The public README screenshot uses synthetic fixtures.

### Package and JSP compilation

Java compilation and Tomcat Jasper precompilation completed with zero errors. The archive includes 28 production JSPs and 36 reachable fragments. There are zero quarantined JSPs. The WAR audit checked 406 entries and found no retired views, private configuration, or test-only classes. The packaged CSS and JavaScript match the source files. The verified WAR is `target/studypal.war` with SHA-256 `05ef939e9f7f320c5d4d8cfbea9f8585276a19eb1d4fcf3de0f6fdb28f103e9e`.

## Verification commands

From the repository root with Java 21, build the actual WAR and resolve the test classpath. The Web checks use the repository's executable check convention.

```powershell
mvn -B clean package dependency:build-classpath '-Dmdep.outputFile=target/web-test-classpath.txt'
$cp = "target/classes;target/test-classes;" + (Get-Content target/web-test-classpath.txt -Raw).Trim()
java -cp $cp com.studypal.web.bootstrap.WebInfrastructureChecks
java -cp $cp com.studypal.web.controller.account.LoginAttemptsChecks
java -cp $cp com.studypal.web.controller.course.CourseControllerChecks
java -cp $cp com.studypal.web.controller.assignment.AssignmentControllerChecks
java -cp $cp com.studypal.web.controller.assignment.StudentLearningControllerChecks
java -cp $cp com.studypal.DeploymentConfigurationChecks target/studypal.war
```

Run the other executable checks with the same Java 21 test classpath.

```powershell
java -cp $cp com.studypal.ErrorHandlingChecks
java -cp $cp com.studypal.ApplicationAccessPolicyChecks
java -cp $cp com.studypal.JdbcTransactionChecks
java -cp $cp com.studypal.infrastructure.security.PasswordSecurityChecks
java -cp $cp com.studypal.LearningPlannerHttpChecks
java -cp $cp com.studypal.JdbcMySqlChecks --isolated-mysql
java -cp $cp com.studypal.JdbcRepositoryMySqlChecks --isolated-mysql
java -cp $cp com.studypal.ApplicationServiceMySqlChecks --isolated-mysql
java -cp $cp com.studypal.ApplicationPolicyMySqlChecks --isolated-mysql
java -cp $cp com.studypal.LoginIdentifierMySqlChecks --isolated-mysql
java -cp $cp com.studypal.DisabledReinstatementMySqlChecks --isolated-mysql
java -cp $cp com.studypal.infrastructure.bootstrap.InitialAdministratorMySqlChecks --isolated-mysql
```

Use a fresh schema without demo accounts for the initial administrator check. `JdbcMySqlChecks` also works in an empty schema where it can create and drop its own table. Grant the concurrency fixtures read access to the required `performance_schema` lock metadata on the disposable server. Load schema and demo fixtures for the other MySQL business and repository checks. Keep the test databases isolated from deployment.

For each Web or directory integration check, point external database configuration at a separate disposable schema and load [schema.sql](../sql/schema.sql) and [demo-data.sql](../sql/demo-data.sql) there. Some checks persist new fixture accounts and changes to demo accounts. The Web checks start Tomcat on ephemeral loopback ports and use trusted secure connector metadata to test the production cookie attributes.

Run `StudentLearningHttpChecks` with database settings only and without an externally configured AI model. The check supplies the loopback endpoint and synthetic credential and exercises the missing-model branch before configuring its deterministic model.

```powershell
java -cp $cp com.studypal.web.bootstrap.WebHttpChecks --isolated-mysql
java -cp $cp com.studypal.web.bootstrap.AccountWebChecks --isolated-mysql
java -cp $cp com.studypal.AccountDirectoryMySqlChecks --isolated-mysql
java -cp $cp com.studypal.CourseWorkspaceMySqlChecks --isolated-mysql
java -cp $cp com.studypal.web.bootstrap.CourseHttpChecks --isolated-mysql
java -cp $cp com.studypal.TeachingAssignmentMySqlChecks --isolated-mysql
java -cp $cp com.studypal.web.bootstrap.AssignmentHttpChecks --isolated-mysql
java -cp $cp com.studypal.StudentLearningMySqlChecks --isolated-mysql
java -cp $cp com.studypal.web.bootstrap.StudentLearningHttpChecks --isolated-mysql
```

### Full JSP precompilation

After the Maven command above, set `ANT_HOME` to an Apache Ant installation and run the following from the repository root in PowerShell. Jasper and the Servlet/JSP APIs come from the Maven test classpath. Static includes are compiled with their parent JSPs.

```powershell
$web = (Resolve-Path target/studypal).Path
$jspCp = (Get-Content target/web-test-classpath.txt -Raw).Trim() + ";$env:ANT_HOME/lib/*;$web/WEB-INF/classes;$web/WEB-INF/lib/*"
$views = Get-ChildItem $web -Recurse -Filter '*.jsp' | ForEach-Object {
    $_.FullName.Substring($web.Length + 1).Replace('\', '/')
}
java -cp $jspCp org.apache.jasper.JspC -uriroot $web -d target/jasper -compile $views
jar tf target/studypal.war
Get-FileHash target/studypal.war -Algorithm SHA256
```

Confirm Jasper reports zero errors. Compare the WAR entries to the production JSP and fragment inventory. Credentials, real local configuration, retired JSPs, test-only tooling, and generated verification files belong outside the WAR.
