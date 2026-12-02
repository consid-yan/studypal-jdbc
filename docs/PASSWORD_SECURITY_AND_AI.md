# Password security and AI-assisted planning

## Passwords

`PasswordHasher.hash` produces a `PasswordHash` for storage. `verify` returns `true` for a match and `false` for a valid candidate that does not match a supported hash. The account domain and JDBC repositories continue to work with the encoded value. Account views omit supplied passwords and stored hashes.

Password4j 1.8.4 generates Argon2id version 19 hashes with 19,456 KiB of memory, two iterations, one lane, a new 16-byte salt from `SecureRandom`, and a 32-byte digest. The PHC string carries the algorithm, version, work parameters, salt and digest. It fits the `USER_ACCOUNT.password_hash` column. The nine independently salted hashes in `../sql/demo-data.sql` use this profile and verify against the documented local fixture password. [Password4j documentation](https://password4j.com/get-started.html)

Verification validates the PHC format before asking Password4j to use the encoded parameters. It accepts the generation profile and the 12,288 KiB, three-iteration, single-lane profile, both with a 32-byte digest and an 8–32-byte salt. The explicit profiles bound Password4j's retained memory because the library caches Argon2 instances by parameters. Add new profiles deliberately when migrating credentials. If a later service supports rehashing, it can compute the replacement after successful verification and write it conditionally on the credential still matching the verified snapshot. [OWASP Argon2id parameter profiles](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html#argon2id)

Null, blank or malformed Unicode passwords raise `DomainException(INVALID_VALUE)`. Passwords are used as UTF-8 with all characters and surrounding whitespace preserved. Invalid, unsupported or plaintext stored values raise `ApplicationException(PERSISTENCE_FAILURE)` with a `DATA_INTEGRITY_FAILURE` cause. The Application enum had no code for cryptographic runtime failure, so `PASSWORD_HASHING_FAILURE` covers this server error separately. Diagnostics omit password and encoded hash values.

## Login timing and authenticated sessions

Login looks up a snapshot through the unified username and email namespace. For a valid password input, an active account runs one real verification. Unknown and disabled accounts run one dummy Argon2id verification using the current generation profile. The dummy hash is generated once at startup and its verification result is discarded. The code validates a disabled account's stored encoding without verifying its password. Corrupt stored values remain server-side integrity failures with a generic error. Argon2 runs without an open Application transaction or row lock. Only a successful real verification takes a shared account lock and checks that the account, hash, and identifier still agree before returning an identity.

The login servlet admits attempts after CSRF and form validation. Its per-instance limits are 10 per source, 120 overall in a 60-second fixed window, and four simultaneous attempts. Both real and dummy verifications share those limits. The fixed window and per-source budget can affect users behind a shared IP. Multiple instances have independent limits. The timing mitigation makes the expensive work comparable for ordinary failures. Lookup paths and cache state can still differ. Accepted legacy cost profiles, invalid input, successful logins, network latency, and JVM scheduling can also produce different timings. [Local release measurements](WEB_MIGRATION.md#w07-release-verification)

The server-side session stores the user ID and the validated Argon2 salt as a non-secret credential version. The encoded verifier and digest stay in the persistence and verification path. Each password replacement generates a fresh 128-bit salt. The existing account revalidation takes a shared lock and compares the current marker before protected request dispatch. Successful replacement invalidates the initiating session and redirects to sign-in. Other browsers receive HTTP 401 and lose their session on the next protected request. In-flight requests already admitted can complete. Disablement still rejects protected access while disabled and invalidates sessions that observe it. If an idle session spans disablement and re-enablement without observing the disabled state, re-enablement leaves the existing eligibility rules in effect. An operator replacing a stored verifier outside the application must use a fresh independently salted encoding. No database schema migration is required.

## AI configuration

The planner resolves settings on first use and reuses its configured HTTP client. The first nonblank JVM property, environment variable, or explicitly selected external file entry supplies each setting. For local development, copy the example file outside the application resource directories and select it with `-Dstudypal.config` or `STUDYPAL_CONFIG`. [Deployment configuration](DEPLOYMENT_CONFIGURATION.md)

| JVM or file property | Environment variable | Value |
| --- | --- | --- |
| `studypal.ai.enabled` | `STUDYPAL_AI_ENABLED` | Defaults to `true`. Set `false` to disable planning explicitly. |
| `studypal.ai.apiUrl` | `STUDYPAL_AI_API_URL` | API base URL or full endpoint ending in `/chat/completions`. A base URL should include any provider version prefix such as `/v1`. |
| `studypal.ai.apiKey` | `STUDYPAL_AI_API_KEY` | Provider Bearer token. |
| `studypal.ai.model` | `STUDYPAL_AI_MODEL` | Provider model identifier. |
| `studypal.ai.connectTimeoutMs` | `STUDYPAL_AI_CONNECT_TIMEOUT_MS` | Connection timeout in milliseconds. Defaults to 5,000. |
| `studypal.ai.requestTimeoutMs` | `STUDYPAL_AI_REQUEST_TIMEOUT_MS` | Exchange timeout, including the response body. Defaults to 30,000 milliseconds. |
| `studypal.ai.responseFormat` | `STUDYPAL_AI_RESPONSE_FORMAT` | `prompt` by default. Select `json_object` or `json_schema` for a provider and model that support that option. |

Timeouts accept 1–300,000 milliseconds. Supply HTTPS for remote endpoints. For local development, HTTP is permitted on `127.0.0.1` or `[::1]` with a direct connection. Endpoint URLs must omit embedded credentials, query parameters and fragments. The client sends the key in the `Authorization` header, disables redirects, and redacts the configuration string. Missing, invalid or disabled settings are reported when planning is requested and allow normal startup.

## Planner contract and provider behavior

`LearningPlanner.suggest(title, description)` accepts assignment text from an authorized caller. It sends a nonstreaming Chat Completions POST with the configured model, fixed system instructions and a user message containing a JSON object with only the assignment `title` and `description`. The instructions ask for about three to five actionable learning steps that preserve the academic requirements and treat assignment text as data. Provider-specific JSON options are opt-in. [Chat Completions request and response](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create)

The adapter reads a single `choices[0].message.content` string containing `{"suggestions":[{"title":"Review the rubric","description":null}]}`. It independently validates both JSON layers, bounds the response body to 128 KiB, and accepts one to five immutable suggestions. Titles must be nonblank and fit 200 Unicode code points. Optional descriptions must fit 65,535 UTF-8 bytes. Additional suggestion fields, partial completions, refusals and tool calls fail validation.

HTTP errors, broken connections, deadlines, interruptions and invalid responses all surface as `ApplicationException(EXTERNAL_SERVICE_FAILURE)`. Typed Infrastructure causes distinguish configuration, timeout, transport/HTTP status, and response validation. Diagnostics omit headers, credentials, and assignment or provider text. Cancellation preserves the calling thread's interrupt flag. The student can proceed with manual planning after a failure. Verification uses a loopback mock provider.

## Application and Web boundaries

- Hashing and current-password verification run outside write transactions. A password change locks the account exclusively and rechecks its active state and original verifier before writing.
- The planner snapshots authorized assignment text inside a transaction and calls the provider after releasing all database locks. Student identity, private notes, learning history, formal progress, and feedback stay in StudyPal.
- Suggestions are escaped when rendered. The student selects and edits drafts before saving. Acceptance runs in a separate transaction that revalidates eligibility and ownership. Suggestions do not change formal assignment or progress state.

## Verification

Run the standalone `PasswordSecurityChecks`, `LearningPlannerHttpChecks`, `AccountWebChecks`, and `StudentLearningHttpChecks` using the release verification commands. The HTTP AI checks use a synthetic token and a deterministic loopback provider. [Verification commands](WEB_MIGRATION.md#verification-commands)
