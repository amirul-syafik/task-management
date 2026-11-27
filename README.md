# Task Management REST API

A Spring Boot REST API for authenticated task management. The project is built for a senior software engineering assessment and includes JWT authentication, database-backed roles, task ownership and assignment checks, optimistic concurrency, and PostgreSQL migrations.

## Technology stack

- Java 17 and Spring Boot 4.1.2
- Maven Wrapper
- Spring MVC, Spring Security OAuth 2.0 Resource Server, Spring Data JPA
- PostgreSQL and Flyway
- Jakarta Bean Validation
- Testcontainers PostgreSQL integration tests

## Repository layout

- `src/main/java/com/amirul/taskmanagement/` — Spring Boot application, authentication/security, user management, task API, services, repositories, entities, DTOs, and error handling.
- `src/main/resources/application.yaml` — datasource, Hibernate, Flyway, JWT issuer, and CORS configuration (credentials and RSA key paths come from the environment).
- `src/main/resources/db/migration/` — ordered PostgreSQL migrations V1 through V4.
- `src/test/java/` — backend unit tests and PostgreSQL/Testcontainers integration tests.
- `frontend/` — Angular standalone Workroom application, its tests, and frontend documentation.
- `postman/` — API collection and blank-placeholder local environment.

## Prerequisites

- Java 17
- PostgreSQL 16 or compatible
- A local RSA 2048-bit key pair in PKCS#8 private and X.509 public PEM formats (Java 17 can generate these with its built-in cryptography APIs; OpenSSL is optional)
- Docker for PostgreSQL integration tests
- PowerShell and the included Maven Wrapper for the commands below

## PostgreSQL setup

Create the database and an application database user before starting the API. For example, from `psql` as a database administrator (replace the placeholder values locally):

```sql
CREATE ROLE task_management_app LOGIN PASSWORD '<set-a-local-password>';
CREATE DATABASE task_management OWNER task_management_app;
```

The runtime database user must be able to create and alter objects for Flyway migrations. Do not put the database password in this README, Postman collection, or source control.

Set the connection variables in the PowerShell session used to run the application:

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/task_management"
$env:DB_USERNAME = "task_management_app"
$secureDbPassword = Read-Host "Database password" -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", $secureDbPassword).Password
```

At startup, Flyway applies `src/main/resources/db/migration/V1__create_users.sql` through `V4__require_password_change_and_add_credential_version.sql` in order and records them in its schema history. V4 adds `password_change_required` and `credential_version`; existing users receive `FALSE` and `0`, so migration does not unexpectedly lock existing accounts or invalidate their legacy tokens. Hibernate is configured with `ddl-auto: validate`: it checks mappings against the migrated schema and does not create or update tables.

All database timestamps use PostgreSQL `TIMESTAMPTZ`; Hibernate JDBC timestamp handling is set to UTC. Task due dates are supplied as offset-aware ISO 8601 timestamps and represented in responses as UTC instants.

## RSA keys and JWT configuration

The application requires an RSA private key for signing and a matching public key for verification. Generate a local 2048-bit key pair in the ignored `.local-secrets` directory. The commands below use OpenSSL; a Java 17 `KeyPairGenerator` utility can produce the same unencrypted PKCS#8 private PEM and X.509 SubjectPublicKeyInfo public PEM when OpenSSL is unavailable.

```powershell
New-Item -ItemType Directory -Force .local-secrets | Out-Null
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out .local-secrets/jwt-private.pem
openssl pkey -in .local-secrets/jwt-private.pem -pubout -out .local-secrets/jwt-public.pem
$env:JWT_PRIVATE_KEY_FILE = ([System.Uri]::new((Resolve-Path .local-secrets/jwt-private.pem).Path)).AbsoluteUri
$env:JWT_PUBLIC_KEY_FILE = ([System.Uri]::new((Resolve-Path .local-secrets/jwt-public.pem).Path)).AbsoluteUri
$env:JWT_ISSUER = "https://task-management-api"
```

Both key variables must be `file:` URIs. The application validates that the files are readable, contain matching RSA keys, and use an adequate key size. Keep the private key restricted to the application user; never commit it or paste it into Postman.

Access tokens are signed with **RS256**, last **15 minutes**, and contain `iss`, `sub` (the user UUID), `iat`, `exp`, `jti`, and `role` claims. JWT validation checks the signature and algorithm, issuer, timestamps with zero allowed clock skew, required claims, account existence, and token revocation. The authorization decision for task access uses the caller's current database role, not the JWT role claim.

`JWT_ISSUER` is optional; the default is `https://task-management-api`. The key file variables are required.

## Bootstrap the first ADMIN

There is no public registration endpoint. To create an initial ADMIN, set both bootstrap variables for a startup when no ADMIN exists:

```powershell
$env:BOOTSTRAP_ADMIN_USERNAME = "admin"
$secureAdminPassword = Read-Host "Initial admin password" -AsSecureString
$env:BOOTSTRAP_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new("", $secureAdminPassword).Password
```

The startup runner trims and lowercases the username and stores a BCrypt password hash. Use a password of 12 to 72 characters and no more than 72 UTF-8 bytes. A newly bootstrapped ADMIN must change this temporary password before using business APIs. It creates the ADMIN only when the database has no ADMIN. If only one variable is set, startup fails. If an ADMIN already exists, it is left unchanged; a username already held by a non-admin account causes startup to fail. After the initial account is created, remove the bootstrap values from the session:

```powershell
Remove-Item Env:BOOTSTRAP_ADMIN_USERNAME, Env:BOOTSTRAP_ADMIN_PASSWORD -ErrorAction SilentlyContinue
```

## Run the application

With PostgreSQL, RSA key, and database environment variables configured:

```powershell
./mvnw.cmd spring-boot:run
```

The API listens on `http://localhost:8080` by default.

The Angular application is in `frontend/`. See [frontend/README.md](frontend/README.md) for Node/npm requirements, CORS setup, and startup commands. Dashboard data is derived from task-list requests; the backend does not expose a dedicated dashboard API endpoint.

## API conventions

All API paths are under `/api/v1`. Except for login, requests require `Authorization: Bearer <access-token>`. There is no refresh-token flow. Newly created employee accounts are also provisioned with a temporary password and must change it before accessing business APIs.

### Authentication endpoints

| Method and path | Request | Success | Notes |
| --- | --- | --- | --- |
| `POST /api/v1/auth/login` | `{"username":"...","password":"..."}` | `200` with `accessToken`, `tokenType`, `expiresIn` | Invalid credentials return a generic `401`; credentials are never distinguished by username existence. |
| `POST /api/v1/auth/change-password` | Bearer token; `{"currentPassword":"...","newPassword":"..."}` | `204 No Content` | Changes only the authenticated account password; no target ID is accepted. Current-password mismatch or unchanged password returns a safe `400`; field validation errors also return `400`. |
| `POST /api/v1/auth/logout` | Bearer token | `204 No Content` | Revokes this access token server-side. |
| `GET /api/v1/users/me` | Bearer token | `200` with `id`, `username`, `role`, `passwordChangeRequired` | Returns the authenticated user's profile, including persisted mandatory-change state. |
| `GET /api/v1/users` | ADMIN | `200` with a paginated list of safe `id`, `username`, and `role` fields | Administrative employee directory. Supports `page` (default `0`) and `size` (default `100`, max `100`). |
| `GET /api/v1/users/assignable` | Bearer token (ADMIN or USER) | `200` with a paginated list containing only `id` and `username` | Minimal account choices for assigning PENDING tasks. The authenticated account is excluded before pagination. Supports `page` (default `0`) and `size` (default `100`, max `100`). |
| `POST /api/v1/users` | ADMIN | `201 Created` with `id`, `username`, and `role` | Creates a USER by default; ADMIN may explicitly request either supported role. Username is normalized and password is BCrypt-hashed. Duplicate usernames return `409`. New USER and ADMIN accounts must change their temporary password before business API access. |

Logout stores a SHA-256 hash of the token's `jti` in `revoked_tokens`; it does not store the raw token. Each authenticated request checks that the account still exists and the token has not been revoked. Reusing a logged-out token returns `401`.

### Task endpoints

| Method and path | Access | Success | Behavior |
| --- | --- | --- | --- |
| `POST /api/v1/tasks` | ADMIN, USER | `201 Created` | Creates a PENDING, unassigned task. Creator comes from the authenticated subject. The response includes a `Location` header. |
| `GET /api/v1/tasks` | ADMIN, USER | `200 OK` | ADMIN sees all tasks. USER sees tasks they created or are assigned to. |
| `GET /api/v1/tasks/{id}` | ADMIN, USER | `200 OK` | USER can see only created or assigned tasks. Inaccessible and missing IDs both return `404`. |
| `PUT /api/v1/tasks/{id}` | ADMIN; USER if creator or assignee | `200 OK` | Updates title, description, priority, and due date only while PENDING or IN_PROGRESS. COMPLETED tasks are read-only (`409`). |
| `PATCH /api/v1/tasks/{id}/assignee` | ADMIN; USER if creator | `200 OK` | Assigns an existing user or clears the assignee with explicit `null`; only while task status is `PENDING`. COMPLETED tasks are read-only (`409`). |
| `PATCH /api/v1/tasks/{id}/status` | ADMIN; USER if assignee for execution | `200 OK` | Requires an assignee before start; only the assignee or ADMIN may start/complete. COMPLETED tasks are read-only (`409`). |
| `DELETE /api/v1/tasks/{id}` | ADMIN; USER if creator and PENDING | `204 No Content` | ADMIN or creator may delete PENDING; only ADMIN may delete IN_PROGRESS; no one may delete COMPLETED. |

`TaskResponse` contains `id`, `title`, `description`, `status`, `priority`, `createdBy` (UUID), `createdByUsername`, `assignedTo` (UUID or null), `assignedToUsername` (nullable), `dueDate`, `createdAt`, `updatedAt`, and `version`. Dates in responses are UTC ISO 8601 instants. UUID identifiers remain available for API compatibility; display clients should show usernames. No JPA entities or password hashes are returned.

### Password management

The first password for a new employee account or a fresh bootstrap ADMIN is temporary. Login still returns an access token, and `/api/v1/users/me` reports `passwordChangeRequired: true`; however, the backend rejects other protected business API requests with `403` Problem Details and code `PASSWORD_CHANGE_REQUIRED`. The change-password page is allowed, as are logout and the profile request needed to render that page. A user may also change a password voluntarily when the flag is false.

`POST /api/v1/auth/change-password` accepts only `currentPassword` and `newPassword`. The new password must be 12–72 characters and at most 72 UTF-8 bytes for BCrypt. The API rejects an incorrect current password and a new password equal to the current password. Passwords and hashes are never included in responses or logs. A successful request returns `204`, clears the mandatory-change flag, and increments the persisted credential version. Newly issued JWTs carry that version; every token issued to the account before the change becomes invalid, while unrelated accounts and tokens issued before V4 remain valid according to the migration's zero default. The existing JTI logout revocation remains in effect.

#### Create and update fields

Create body:

```json
{
  "title": "Prepare assessment notes",
  "description": "Collect review points",
  "priority": "MEDIUM",
  "dueDate": "2027-03-10T12:00:00+08:00"
}
```

Update uses the same fields. `title` is required, nonblank, and limited to 200 characters. `priority` is required and must be `LOW`, `MEDIUM`, or `HIGH`. `description` is optional/null and limited to 10,000 characters. `dueDate` is optional/null; when supplied it must be an offset-aware ISO 8601 timestamp such as `2027-03-10T12:00:00+08:00`. Sending `null` for description or due date clears that value on update.

The create and update DTOs exclude task ID, creator, assignee, status, version, and timestamps. Unknown JSON fields are not bound to those properties. The application rejects JSON request bodies larger than **1 MiB (1,048,576 bytes)** with `413 Payload Too Large`.

#### List pagination and filters

`GET /api/v1/tasks` supports:

| Query parameter | Default | Rules |
| --- | --- | --- |
| `page` | `0` | Zero-based, nonnegative. |
| `size` | `20` | Between 1 and 100. Calculated offset may not exceed 100,000 rows. |
| `sort` | `createdAt,desc` | Comma-separated field and direction. Allowed fields: `id`, `title`, `status`, `priority`, `dueDate`, `createdAt`, `updatedAt`; direction is `asc` or `desc`. |
| `status` | none | `PENDING`, `IN_PROGRESS`, or `COMPLETED`. |
| `priority` | none | `LOW`, `MEDIUM`, or `HIGH`. |
| `dueDateFrom` | none | Offset-aware ISO 8601 timestamp; inclusive lower bound. |
| `dueDateTo` | none | Offset-aware ISO 8601 timestamp; inclusive upper bound. |

Filters combine with AND and do not widen USER visibility. When a due-date bound is provided, tasks with a null due date do not match that bound. Reversed due-date ranges, invalid filters, pagination, or sorting return `400` Problem Details. The list response is a Spring Data `Page` containing `content` and page metadata.

#### Assignment and status behavior

Assignment body:

```json
{"assigneeId":"<existing-user-uuid>"}
```

Use `{"assigneeId":null}` to unassign. The property must be present. The creator or ADMIN can assign, reassign, or unassign only while the task is `PENDING`; an assignee who is not the creator receives `403`. ADMIN users may be assignees, and the creator may also be the assignee. A nonexistent target returns `404` with a generic `Assignee not found` detail. Assignment acquires a row lock and checks the latest persisted task version and status. Attempts after work starts return `409`; completed tasks are read-only and return `409`.

The ADMIN-only employee directory at `GET /api/v1/users` returns account ID, username, and role, never password hashes. Authenticated ADMIN and USER accounts can use `GET /api/v1/users/assignable`, which returns only account ID and username for assignment choices. The server excludes the authenticated account using the JWT subject before paging, so page counts and subsequent pages remain accurate without trusting a client-supplied identity. Both user-list endpoints accept `page` from `0` and `size` from `1` to `100` (default `100`); offsets above `100,000` are rejected. Account creation requires a nonblank username of at most `100` characters and a nonblank password of `12` to `72` characters, with no more than `72` UTF-8 bytes for BCrypt compatibility. The optional `role` field accepts only `USER` or `ADMIN` and defaults to `USER`; only an authenticated ADMIN can create an account.

Supported status transitions are:

- `PENDING` → `IN_PROGRESS`
- `IN_PROGRESS` → `COMPLETED`

No reopening transition is implemented. Other transitions return `400` Problem Details. A task must have an assignee before starting; even ADMIN cannot start an unassigned task (`409`, `TASK_ASSIGNEE_REQUIRED`). Only the current assignee or ADMIN can start or complete a task; a creator who is not the assignee may edit eligible task details but cannot execute the work (`403`).

Task details may be edited by ADMIN, creator, or assignee while the task is `PENDING` or `IN_PROGRESS`. Once status becomes `COMPLETED`, details, assignment, status, and deletion are all blocked, including for ADMIN, with `409 Conflict` and `TASK_COMPLETED_READ_ONLY`. Deletion is lifecycle dependent: ADMIN or creator may delete a `PENDING` task; only ADMIN may delete an `IN_PROGRESS` task; no role may delete a `COMPLETED` task. Mutations acquire a task row lock before checking the current state and submitted version, so competing requests cannot use stale state to skip these rules.

#### ETag and optimistic locking

Task responses contain the numeric `version`. `POST /tasks` and `GET /tasks/{id}` do not currently emit an ETag header; use their response `version` to form a quoted ETag, for example `version: 0` becomes `If-Match: "0"`. Successful `PUT`, assignment, and status changes return the new quoted ETag header. All four mutation operations (`PUT`, both `PATCH` endpoints, and `DELETE`) require `If-Match`.

- Missing `If-Match`: `428 Precondition Required`
- Malformed or non-quoted version ETag: `400 Bad Request`
- Stale version: `409 Conflict`

The entity's JPA `@Version` check also protects overlapping database writes. On conflict, retrieve the latest task and retry with its current version.

## Authorization summary

| Operation | ADMIN | USER |
| --- | --- | --- |
| Create task | Yes | Yes |
| List tasks | All tasks | Created or assigned tasks only |
| View task by ID | Any task | Created or assigned tasks only |
| Update details | Any task | Created or assigned tasks only |
| Assign/unassign PENDING task | Any task | Creator only; assignee-only USER gets `403` |
| Assign/reassign/unassign IN_PROGRESS or COMPLETED task | No (`409`) | No (`409`) |
| Change status | Any task, but it must be assigned before start | Current assignee only; creator status alone is insufficient |
| Delete PENDING | Any task | Creator only |
| Delete IN_PROGRESS | Any task | No (`403`) |
| Delete COMPLETED | No (`409`) | No (`409`) |

Resource-level checks use the database user and current role. USER requests for unrelated task IDs receive `404` rather than revealing that the task exists.

## Error responses and validation

Application errors use RFC 9457-style Problem Details JSON (`type`, `title`, `status`, and `detail`). Lifecycle conflicts also include a stable `code` such as `TASK_ASSIGNEE_REQUIRED`, `TASK_COMPLETED_READ_ONLY`, or `TASK_VERSION_CONFLICT`. Bean validation failures use `400` with a generic detail and an `invalidFields` list. Malformed JSON, invalid enum values, UUID parameters, and invalid query parameters return `400`. Missing/inaccessible tasks return `404`; missing assignees return `404`; execution permission failures return `403`; stale versions and lifecycle conflicts return `409`; oversized JSON returns `413`. Unexpected application or infrastructure failures return a generic `500` response without internal messages.

Security failures use the same Problem Details media type. Missing or invalid bearer tokens return `401` and include `WWW-Authenticate: Bearer`.

Cross-origin requests are disabled by default. Set `CORS_ALLOWED_ORIGINS` to a comma-separated list of exact trusted origins. Wildcards are rejected. Allowed methods include `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, and `OPTIONS`; allowed headers include `Authorization`, `Content-Type`, `Accept`, and `If-Match`.

## Postman

Import `postman/Task-Management-API.postman_collection.json` and `postman/Task-Management-API.postman_environment.json`. Set the environment's admin/user credentials locally, select the environment, and run the ADMIN or USER folder. Login scripts save the access token. Task scripts save task IDs and derive the initial ETag from the response version when the endpoint does not return an ETag header. Update, assignment, status, and deletion requests send the stored `If-Match` value. The Account Management folder includes directory, assignable-user, account-creation, and temporary-password change requests; use only disposable accounts when running creation and first-login sequences.

The Postman files contain blank credential variables only. A USER account can be provisioned by an administrator through `POST /api/v1/users`; public registration is not implemented. Provisioned accounts must change their temporary password before continuing to normal API requests. The ADMIN profile request defaults `assigneeId` to the authenticated ADMIN account ID when the variable is blank; set it to another existing account ID to demonstrate assignment to a colleague. The ADMIN flow assigns a PENDING task before starting it, verifies completed-task deletion is rejected, then creates and deletes a separate PENDING task. The USER flow self-assigns before starting, then verifies assignment locking and the USER deletion restriction for an IN_PROGRESS task.

## Tests

Run compilation and test compilation with:

```powershell
./mvnw.cmd -DskipTests test-compile
```

Run the complete suite with Docker available:

```powershell
./mvnw.cmd test
```

`TaskManagementApplicationTests` uses a PostgreSQL 16 Testcontainers container to verify migrations, PostgreSQL constraints, persistence, concurrency, and HTTP flows. Docker is required; an in-memory database is not used as a substitute.

For Docker-independent tests, select the unit test classes (including task, JWT, authentication, and validation tests) with Maven Surefire's `-Dtest` option. In the current development environment, the tests are run with the cached Byte Buddy agent in Surefire's `-DargLine` because Mockito's dynamic attach is restricted. That workaround is environment-specific and does not change project dependencies or the POM.

The Docker-independent class selection used for the assessment suite is:

```powershell
./mvnw.cmd '-Dtest=!TaskManagementApplicationTests' test
```

If the machine's Maven cache is locked or not writable, set `MAVEN_OPTS` to a writable Maven local repository. Where Mockito agent attachment is restricted, pass Surefire `-DargLine` with `-javaagent:<path-to-cached-byte-buddy-agent-jar>` and `-Djdk.net.URLClassPath.disableClassPathURLCheck=true`; use the cached agent version resolved by the project rather than adding a dependency.

### Latest acceptance evidence

The following are the **confirmed cumulative project results**. PostgreSQL integration and acceptance checklist results are user-confirmed; the finalization run below records what was independently executed during repository preparation.

- Backend: 94 Docker-independent tests and 25 PostgreSQL integration tests passed (119 total).
- Frontend: 71 Angular tests passed across 12 test files; production build passed without stylesheet-budget warnings.
- Combined automated tests: 190 passed (119 backend and 71 frontend).
- Acceptance checks: 41 Phase 7, 52 Phase 7A, and 37 Phase 7B checks passed (130 cumulative checks).
- Confirmed coverage includes PostgreSQL V4 migration and existing-account compatibility, task-record preservation, concurrent password-change protection, Postman ADMIN/USER workflows, password management, and Phase 7B branding, account navigation, responsiveness, and accessibility.

The Phase 7B acceptance checks and PostgreSQL results above were user-confirmed; they are not represented as newly executed in this documentation and commit-preparation pass. If Docker or PostgreSQL is unavailable during later verification, the Testcontainers suite cannot be independently rerun; do not substitute an in-memory database.

During Phase 7B implementation, Codex independently ran the Angular suite (71 tests across 12 files), the production build, and `git diff --check`; all passed, and the build emitted no stylesheet-budget warnings. Backend tests were not rerun for Phase 7B because no backend files changed. The 94 Docker-independent and 25 PostgreSQL test results remain the previously verified/user-confirmed backend results described above.

## Current limitations

- No public registration, forgotten-password recovery, administrator password reset for another employee, or refresh-token flow.
- No task deletion recovery/soft-delete; deletion is permanent.
- No OpenAPI document is included; the README and Postman collection are the API references.
- Existing accounts are not automatically forced to change passwords by V4; the new migration defaults the required-change flag to false and the credential version to zero.
- JWT validation checks current account and revocation state in PostgreSQL, so authenticated API calls depend on database availability. Requests authenticated before a password change are not retroactively cancelled while already in progress.
- Bootstrap ADMIN creation is intended for single-instance initialization; simultaneous bootstrap on multiple application instances may race.
- Production-scale load testing, independent penetration testing, and production deployment verification are outside the completed acceptance scope.
