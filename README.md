# Task Management REST API

A Spring Boot REST API for authenticated task management. The project is built for a senior software engineering assessment and includes JWT authentication, database-backed roles, task ownership and assignment checks, optimistic concurrency, and PostgreSQL migrations.

## Technology stack

- Java 17 and Spring Boot 4.1.2
- Maven Wrapper
- Spring MVC, Spring Security OAuth 2.0 Resource Server, Spring Data JPA
- PostgreSQL and Flyway
- Jakarta Bean Validation
- Testcontainers PostgreSQL integration tests

## Prerequisites

- Java 17
- PostgreSQL 16 or compatible
- OpenSSL for generating a local RSA key pair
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

At startup, Flyway applies `src/main/resources/db/migration/V1__create_users.sql`, `V2__create_tasks.sql`, and `V3__create_revoked_tokens.sql` in order and records them in its schema history. Hibernate is configured with `ddl-auto: validate`: it checks mappings against the migrated schema and does not create or update tables.

All database timestamps use PostgreSQL `TIMESTAMPTZ`; Hibernate JDBC timestamp handling is set to UTC. Task due dates are supplied as offset-aware ISO 8601 timestamps and represented in responses as UTC instants.

## RSA keys and JWT configuration

The application requires an RSA private key for signing and a matching public key for verification. Generate a local 2048-bit key pair in the ignored `.local-secrets` directory:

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

The startup runner trims and lowercases the username and stores a BCrypt password hash. It creates the ADMIN only when the database has no ADMIN. If only one variable is set, startup fails. If an ADMIN already exists, it is left unchanged; a username already held by a non-admin account causes startup to fail. After the initial account is created, remove the bootstrap values from the session:

```powershell
Remove-Item Env:BOOTSTRAP_ADMIN_USERNAME, Env:BOOTSTRAP_ADMIN_PASSWORD -ErrorAction SilentlyContinue
```

## Run the application

With PostgreSQL, RSA key, and database environment variables configured:

```powershell
./mvnw.cmd spring-boot:run
```

The API listens on `http://localhost:8080` by default.

## API conventions

All API paths are under `/api/v1`. Except for login, requests require `Authorization: Bearer <access-token>`. There is no refresh-token flow.

### Authentication endpoints

| Method and path | Request | Success | Notes |
| --- | --- | --- | --- |
| `POST /api/v1/auth/login` | `{"username":"...","password":"..."}` | `200` with `accessToken`, `tokenType`, `expiresIn` | Invalid credentials return a generic `401`; credentials are never distinguished by username existence. |
| `GET /api/v1/users/me` | Bearer token | `200` with `id`, `username`, `role` | Returns the authenticated user's profile. |
| `POST /api/v1/auth/logout` | Bearer token | `204 No Content` | Revokes this access token server-side. |

Logout stores a SHA-256 hash of the token's `jti` in `revoked_tokens`; it does not store the raw token. Each authenticated request checks that the account still exists and the token has not been revoked. Reusing a logged-out token returns `401`.

### Task endpoints

| Method and path | Access | Success | Behavior |
| --- | --- | --- | --- |
| `POST /api/v1/tasks` | ADMIN, USER | `201 Created` | Creates a PENDING, unassigned task. Creator comes from the authenticated subject. The response includes a `Location` header. |
| `GET /api/v1/tasks` | ADMIN, USER | `200 OK` | ADMIN sees all tasks. USER sees tasks they created or are assigned to. |
| `GET /api/v1/tasks/{id}` | ADMIN, USER | `200 OK` | USER can see only created or assigned tasks. Inaccessible and missing IDs both return `404`. |
| `PUT /api/v1/tasks/{id}` | ADMIN; USER if creator or assignee | `200 OK` | Updates title, description, priority, and due date. Protected task fields are not request fields. |
| `PATCH /api/v1/tasks/{id}/assignee` | ADMIN only | `200 OK` | Assigns an existing user or clears the assignee with explicit `null`. |
| `PATCH /api/v1/tasks/{id}/status` | ADMIN; USER if creator or assignee | `200 OK` | Applies one of the supported status transitions below. |
| `DELETE /api/v1/tasks/{id}` | ADMIN; USER if creator or assignee | `204 No Content` | Deletes only the task. |

`TaskResponse` contains `id`, `title`, `description`, `status`, `priority`, `createdBy` (UUID), `assignedTo` (UUID or null), `dueDate`, `createdAt`, `updatedAt`, and `version`. Dates in responses are UTC ISO 8601 instants. No JPA entities or password hashes are returned.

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

Use `{"assigneeId":null}` to unassign. The property must be present. ADMIN users may be assignees, and the creator may also be the assignee. A nonexistent target returns `404` with a generic `Assignee not found` detail. A USER attempting assignment receives `403`.

Supported status transitions are:

- `PENDING` → `IN_PROGRESS`
- `IN_PROGRESS` → `COMPLETED`

No reopening transition is implemented. Other transitions return `400` Problem Details.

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
| Assign/unassign | Any task | No (`403`) |
| Change status | Any task | Created or assigned tasks only |
| Delete | Any task | Created or assigned tasks only |

Resource-level checks use the database user and current role. USER requests for unrelated task IDs receive `404` rather than revealing that the task exists.

## Error responses and validation

Application errors use RFC 9457-style Problem Details JSON (`type`, `title`, `status`, and `detail`). Bean validation failures use `400` with a generic detail and an `invalidFields` list. Malformed JSON, invalid enum values, UUID parameters, and invalid query parameters return `400`. Missing/inaccessible tasks return `404`; missing assignees return `404`; assignment forbidden to USER returns `403`; stale versions return `409`; oversized JSON returns `413`. Unexpected application or infrastructure failures return a generic `500` response without internal messages.

Security failures use the same Problem Details media type. Missing or invalid bearer tokens return `401` and include `WWW-Authenticate: Bearer`.

Cross-origin requests are disabled by default. Set `CORS_ALLOWED_ORIGINS` to a comma-separated list of exact trusted origins. Wildcards are rejected. Allowed methods include `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, and `OPTIONS`; allowed headers include `Authorization`, `Content-Type`, `Accept`, and `If-Match`.

## Postman

Import `postman/Task-Management-API.postman_collection.json` and `postman/Task-Management-API.postman_environment.json`. Set the environment's admin/user credentials locally, select the environment, and run the ADMIN or USER folder. Login scripts save the access token. Task scripts save task IDs and derive the initial ETag from the response version when the endpoint does not return an ETag header. Update, assignment, status, and deletion requests send the stored `If-Match` value.

The Postman files contain blank credential variables only. The USER account must be provisioned by an administrator/database setup because public registration is not implemented. Set `assigneeId` to an existing user UUID before running the ADMIN assignment request.

## Tests

Run compilation and test compilation with:

```powershell
./mvnw.cmd -DskipTests test-compile
```

Run the complete suite with Docker available:

```powershell
./mvnw.cmd test
```

`TaskManagementApplicationTests` uses a PostgreSQL 16 Testcontainers container to verify migrations, PostgreSQL constraints, persistence, and HTTP flows. Docker is required; an in-memory database is not used as a substitute.

For Docker-independent tests, select the unit test classes (including task, JWT, authentication, and validation tests) with Maven Surefire's `-Dtest` option. In the current development environment, the tests are run with the cached Byte Buddy agent in Surefire's `-DargLine` because Mockito's dynamic attach is restricted. That workaround is environment-specific and does not change project dependencies or the POM.

The Docker-independent class selection used for the assessment suite is:

```powershell
./mvnw.cmd '-Dtest=TaskServiceTests,TaskCreateRequestValidationTests,TaskAssigneeRequestTests,JsonRequestBodyLimitFilterTests,UsernameNormalizerTests,JwtSecurityUnitTests,AdminBootstrapRunnerTests,JwtConfigurationClockSkewTests,AuthenticationServiceTests,AuthenticationEndpointFailureTests' test
```

If the machine's Maven cache is locked or not writable, set `MAVEN_OPTS` to a writable Maven local repository. Where Mockito agent attachment is restricted, pass Surefire `-DargLine` with `-javaagent:<path-to-cached-byte-buddy-agent-jar>` and `-Djdk.net.URLClassPath.disableClassPathURLCheck=true`; use the cached agent version resolved by the project rather than adding a dependency.

**Current verification limitation:** Docker is unavailable in the current environment, so Testcontainers/PostgreSQL integration tests have not been executed. The Docker-independent tests and compilation results are reported separately in the Phase 4 completion summary.

## Current limitations

- No public registration, password reset, or refresh-token flow.
- No task deletion recovery/soft-delete; deletion is permanent.
- No OpenAPI document is included; the README and Postman collection are the API references.
- PostgreSQL integration tests require Docker and remain unexecuted in the current environment.
