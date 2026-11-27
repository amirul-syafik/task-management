# Workroom frontend

An Angular standalone application for the Task Management API. It uses the existing API for login, current-user profile, task lists, details, creation, updates, assignment, status changes, and deletion. It does not use mock authentication, task records, or user records.

## Requirements and startup

- Node.js 24 and npm
- The Spring Boot API running at `http://localhost:8080`
- An existing API account; public registration is not implemented

From this directory:

```powershell
npm install
npm start
```

Open `http://localhost:4200`. The API base URL defaults to `http://localhost:8080` and is provided by `API_BASE_URL` in `src/app/core/api-config.ts`.

The API only accepts browser origins explicitly listed for CORS. In the backend PowerShell session, set this before starting Spring Boot:

```powershell
$env:CORS_ALLOWED_ORIGINS = "http://localhost:4200"
```

Configure PostgreSQL, RSA JWT key paths, and any initial ADMIN as described in the repository root README.

## Implemented screens and flows

- Workroom branding uses a local W/checkmark SVG for the favicon, sidebar, and login page. The authenticated shell keeps the existing neutral palette and compact navigation; the nonfunctional task-search shortcut and decorative connection dot were removed from the header. Task-list filtering remains available.
- Account controls appear in a responsive top-right dropdown with initials, username, and the human-readable Administrator or Employee role. Change password reuses the existing password-change route; Sign out reuses the existing server-side logout flow. The menu supports outside-click and Escape dismissal, arrow-key navigation, focus restoration, and closes after navigation or action selection.
- The password-change route uses the breadcrumb `Account / Change password`. The duplicate Sign out button was removed from the password form. During mandatory first-login password changes, the shell hides workspace/business navigation while keeping the account dropdown and Sign out available; the mandatory form cannot be cancelled. Voluntary changes retain Cancel.
- Login posts `{ "username", "password" }` to `POST /api/v1/auth/login`. The access token is held in browser `sessionStorage` and sent as a Bearer token only to the configured API origin.
- The protected app loads `GET /api/v1/users/me` to display the username and database-backed role. The profile also reports `passwordChangeRequired`.
- Administrators can open the Employees page to list safe account details and create accounts through the ADMIN-only `/api/v1/users` endpoints. New accounts default to USER, and administrators can explicitly choose ADMIN. The supplied password is temporary; the employee must change it at first sign-in. Account passwords are not displayed again after creation.
- ADMIN and USER accounts can change their own password through the Change password action or the mandatory first-login screen. The UI confirms the new password locally, then posts only `currentPassword` and `newPassword` to `POST /api/v1/auth/change-password`. Successful change clears the local session and returns to login. The backend applies the 12–72 character and 72 UTF-8 byte BCrypt limits.
- Dashboard totals and recent/due task sections are fetched from `GET /api/v1/tasks` using the API's status, due-date, sort, and pagination contracts.
- Task list supports server-side pagination, status and priority filters, and an explicit allowed sort selection. Search filters the currently loaded page because the backend has no free-text search parameter.
- Create, detail, edit, status, assignment, and delete use the matching `/api/v1/tasks` endpoints. Task updates use the version returned in `TaskResponse` to send a quoted `If-Match` value. The backend does not emit an ETag on GET, so the numeric response `version` is the source for the initial precondition. Successful writes use the returned task body/version for subsequent writes.
- Status controls follow `PENDING → IN_PROGRESS → COMPLETED`. A task must be assigned before it can start, and only its current assignee or ADMIN can start or complete it. Completed tasks are read-only to everyone, including ADMIN.
- Detail edits are available to ADMIN, creator, and assignee while PENDING or IN_PROGRESS. Assignment remains creator/ADMIN-only and PENDING-only. Delete requires confirmation: creator/ADMIN for PENDING, ADMIN-only for IN_PROGRESS, and unavailable for COMPLETED.
- Backend `404`, `409` lifecycle/stale-version conflicts, `400`, `403`, network, and unexpected errors are surfaced as user-safe messages. A stale response keeps the edit form open until the user chooses to reload.

## Assignment management

Task assignment is available only for PENDING tasks. Administrators and task creators load account choices from `GET /api/v1/users/assignable`, which returns only user ID and username; the UI displays usernames and submits the selected ID. The server excludes the authenticated user (from the JWT subject) before pagination, so totals and subsequent pages remain accurate. Creators can assign the task to themself, another existing user, or unassign it. Assignee-only users cannot assign or unassign. The employee management directory at `GET /api/v1/users` remains ADMIN-only. The backend enforces permissions and locks assignment after work starts or completes.

The employee creation modal normalizes usernames on the backend and defaults the role to USER. Passwords must be 12–72 characters and no more than 72 UTF-8 bytes for BCrypt compatibility. User accounts cannot access the directory or create accounts; backend authorization enforces this.

New employee accounts and a freshly bootstrapped ADMIN are marked as requiring a password change. Until it succeeds, the backend blocks all business APIs and the frontend guard sends authenticated users to the password-change page; the profile, logout, and password-change routes remain available. Existing accounts are not forced to change after migration. A successful password update increments the account credential version, invalidating every previously issued JWT for that account. This frontend does not store passwords or infer the requirement from JWT claims.

## Roles and task lifecycle

The system roles are `ADMIN` and `USER`; task creator and assignee are relationships on a task, not additional roles. ADMINs can list and view all tasks. USERs can list and view tasks they created or are assigned to. The backend also enforces these resource-level permissions for each request.

Task status transitions are `PENDING → IN_PROGRESS → COMPLETED`; there is no reopening transition. A task must be assigned before it can start. The current assignee or ADMIN can execute a transition, but assignment can be changed only while the task is PENDING, by its creator or ADMIN. Completed tasks are immutable, including for ADMIN. Deletion is allowed for ADMIN or the creator while PENDING, ADMIN only while IN_PROGRESS, and unavailable once COMPLETED.

Task updates, assignment, status changes, and deletion send a quoted version in `If-Match`. A successful update returns a new ETag; stale versions return `409` and the UI offers a reload. The initial version comes from the task response because reads do not currently return an ETag header. Dashboard cards and recent-task sections are derived from the task-list API; there is no dedicated dashboard endpoint.

Login issues an RS256 Bearer token with a 15-minute lifetime. Logout revokes that token's identifier server-side. Password changes increment the account credential version so previously issued tokens for that account are invalidated. The browser keeps the current access token in `sessionStorage`; it does not persist passwords. Refresh tokens are not implemented.

## Build and tests

```powershell
npm run build
npm test -- --watch=false
```

The project uses standalone components, Reactive Forms, strict TypeScript and Angular template checking. No additional frontend dependencies were introduced for task management flows.

The latest Phase 7B verification ran 71 Angular tests across 12 files and a production build; both passed, with no stylesheet-budget warnings. The user-confirmed cumulative results are 119 backend tests (94 Docker-independent and 25 PostgreSQL integration), 71 frontend tests, and 190 automated tests total. The user also confirmed 130 cumulative Phase 7, 7A, and 7B acceptance checks; these are acceptance results, not additional test executions in this frontend README update.

## Scope and limitations

The UI does not provide public registration, forgotten-password recovery, or administrator password resets for another employee. Existing accounts are not automatically required to change password by migration V4. Authenticated API calls rely on current backend database state for role and token-version checks. Production deployment, large-scale load testing, and independent penetration testing are outside the current acceptance scope. See the root README for database setup, complete API contracts, and the user-confirmed verification history.
