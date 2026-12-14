# EduApp REST API

A secured REST backend for managing teachers and user accounts, built with **Spring Boot 4**, **Java 21** and **PostgreSQL**.
It is a customized and substantially hardened version of the educational `eduapp` project (AUEB Coding Factory):
the original CRUD application was extended with a complete account-security layer (temporary passwords delivered by email,
forced password change, account lockout, audit log and TOTP-based multi-factor authentication), a security-focused
code review remediation, Swagger documentation and an automated integration test suite.

---

## Table of contents

1. [Features](#1-features)
2. [Technology stack](#2-technology-stack)
3. [Architecture](#3-architecture)
4. [Domain model and database](#4-domain-model-and-database)
5. [Security design](#5-security-design)
6. [REST API](#6-rest-api)
7. [Error handling](#7-error-handling)
8. [Configuration](#8-configuration)
9. [Running the project locally](#9-running-the-project-locally)
10. [Testing](#10-testing)
11. [Engineering decisions](#11-engineering-decisions)
12. [Known limitations and roadmap](#12-known-limitations-and-roadmap)

---

## 1. Features

**Business functionality**

- Teacher registration (public) with personal information, region and linked user account
- Search, filtering and pagination of teachers; update and soft delete
- Upload of a teacher's own AMKA document (PDF / PNG / JPEG) with content-type detection
- Asynchronous generation of a teacher status report (job id + polling)
- User management for administrators (create user, view user)

**Account security**

- Role- and capability-based authorization (authorities, not roles, protect the endpoints)
- Stateless JWT authentication with typed tokens (`access` / `mfa`)
- Administrator never knows a user's password: the system generates a **temporary password**, sends it by email, and forces a change at first login
- Temporary password expiry (24 h by default), confirmation email after every password change (never containing a password)
- Administrator-initiated password reset, with every sensitive action recorded in an **audit log**
- **Account lockout** after repeated failed logins (5 attempts, 15 minutes by default), with no user enumeration
- **Multi-factor authentication (TOTP)**, RFC 6238 compatible with Google Authenticator, Microsoft Authenticator, Authy etc.; TOTP secrets are **encrypted at rest** (AES-256-GCM)

**Engineering quality**

- Versioned database schema with Flyway (12 migrations, append-only)
- Centralized error handling with a uniform JSON error contract
- Request-scoped logging context (user, IP) and privacy-aware logging (no AMKA, VAT, passwords or emails in logs)
- OpenAPI / Swagger UI documentation for all 16 endpoints
- 21 automated tests running against a real PostgreSQL (Testcontainers)

---

## 2. Technology stack

| Area | Technology |
|---|---|
| Language / runtime | Java 21 |
| Framework | Spring Boot 4.1.1 (Web MVC, Data JPA, Validation, Security, Mail) |
| Build | Gradle (wrapper included) |
| Database | PostgreSQL 18 (Docker) |
| Migrations | Flyway (`flyway-database-postgresql`) |
| Authentication | JWT (jjwt 0.11.5), BCrypt (strength 12) |
| MFA | `dev.samstevens.totp:totp` 1.7.1 (TOTP, QR generation), JDK AES-256-GCM |
| File type detection | Apache Tika |
| API documentation | springdoc-openapi 2.8.9 (Swagger UI) |
| Email (development) | Mailpit (SMTP sink with web UI) |
| Boilerplate reduction | Lombok |
| Testing | JUnit 5, Spring Security Test, MockMvc, Mockito, Testcontainers (PostgreSQL) |

---

## 3. Architecture

The application is a classic layered monolith. Controllers handle HTTP and validation, services contain the business rules
and transactions, repositories talk to the database, and cross-cutting concerns (security, error handling, logging) live in
dedicated packages.

```mermaid
flowchart LR
    Client([Client / Swagger UI]) --> F[Security filter chain<br/>JWT filter, password-change filter]
    F --> C[REST controllers<br/>api]
    C --> V[Validators and DTO validation]
    C --> S[Services<br/>service, authentication]
    S --> R[Repositories<br/>Spring Data JPA]
    R --> DB[(PostgreSQL)]
    S -- after-commit events --> E[Email listener<br/>async] --> M[(SMTP / Mailpit)]
    C -. exceptions .-> EH[ErrorHandler<br/>uniform JSON errors]
```

### Package structure (`gr.aueb.cf.eduapp`)

| Package | Responsibility |
|---|---|
| `api` | REST controllers (`AuthRestController`, `MfaRestController`, `UserRestController`, `TeacherRestController`, `EligibleRestController`) with Swagger annotations |
| `authentication` | `AuthenticationService` (two-step login), `JwtService`, `TotpSecretCipher` (AES-GCM), `CustomUserDetailsService` |
| `security` | `SecurityConfiguration`, `JwtAuthenticationFilter`, `PasswordChangeRequiredFilter`, entry point / access-denied handlers, `SecurityService` (ownership checks) |
| `service` | Business logic: `UserServiceImpl`, `TeacherServiceImpl`, `MfaServiceImpl`, `EligibleServiceImpl`, `EmailServiceImpl`, `EmailNotificationListener` (interfaces prefixed `I…`) |
| `repository` | Spring Data JPA repositories |
| `model` | JPA entities (`User`, `Role`, `Capability`, `Teacher`, `PersonalInfo`, `Attachment`, `Region`, `AuditLog`, `AbstractEntity`) |
| `dto` | Request / response records; DTOs carrying secrets mask them in `toString()` |
| `mapper` | Entity to DTO mapping |
| `validator` | Cross-field and uniqueness validators (`TeacherInsertValidator`, `TeacherEditValidator`, `UserInsertValidator`) |
| `specification` | JPA Specifications for dynamic teacher filtering |
| `core` | Configuration (`MfaConfig`, `AsyncConfig`, `JpaAuditingConfig`, `OpenApiConfig`, `AdminBootstrapConfig`), `ErrorHandler`, `MDCLoggingFilter`, `PasswordGenerator`, enums, events, exceptions |

### Request lifecycle

1. `MDCLoggingFilter` adds `user` and `ip` to the logging context.
2. `JwtAuthenticationFilter` accepts **only `access` tokens**, loads the user and sets the security context.
3. `PasswordChangeRequiredFilter` blocks every request of a user with `mustChangePassword = true` except the password change itself.
4. URL rules in `SecurityConfiguration` and method-level `@PreAuthorize` rules decide authorization; `anyRequest().authenticated()` is the deny-by-default safety net.
5. The controller validates the body (`@Valid` + `BindingResult`) and delegates to a service; checked domain exceptions are translated to HTTP responses by `ErrorHandler`.

---

## 4. Domain model and database

```mermaid
erDiagram
    ROLES ||--o{ USERS : has
    ROLES }o--o{ CAPABILITIES : "roles_capabilities"
    USERS ||--o| TEACHERS : "is a"
    TEACHERS }o--|| REGIONS : "lives in"
    TEACHERS ||--|| PERSONAL_INFORMATION : has
    PERSONAL_INFORMATION |o--o| ATTACHMENTS : "AMKA file"
    USERS ||--o{ AUDIT_LOGS : "actor / target (uuid)"
```

Users carry the security state: `must_change_password`, `temporary_password_expires_at`, `failed_login_attempts`,
`locked_until`, `mfa_enabled` and the encrypted `totp_secret`. Entities expose a public `uuid`; internal numeric ids never
leave the service layer.

### Flyway migrations (append-only)

| Version | Purpose |
|---|---|
| V1 | Initial schema (roles, capabilities, users, regions, attachments, personal information, teachers) |
| V2 | Regions seed data |
| V3 | Roles and base capabilities (`ADMIN`, `EMPLOYEE`, `TEACHER`) |
| V4 | `MANAGE_USERS` capability |
| V5 | `VIEW_USER` capability |
| V6 | `UPLOAD_OWN_AMKA_FILE` capability |
| V7 | `VIEW_TEACHER_REPORT` capability |
| V8 | `email` and `must_change_password` on users |
| V9 | `RESET_USER_PASSWORD` capability |
| V10 | `audit_logs` table |
| V11 | Lockout columns (`failed_login_attempts`, `locked_until`) |
| V12 | MFA columns (`mfa_enabled`, `totp_secret`) |

Hibernate runs with `ddl-auto=validate`: it only verifies that the entities match the schema and never writes to it.

### Roles and capabilities

| Role | Capabilities |
|---|---|
| `ADMIN` | All: `INSERT_TEACHER`, `VIEW_TEACHERS`, `VIEW_TEACHER`, `EDIT_TEACHER`, `DELETE_TEACHER`, `VIEW_ONLY_TEACHER`, `MANAGE_USERS`, `VIEW_USER`, `VIEW_TEACHER_REPORT`, `RESET_USER_PASSWORD` |
| `EMPLOYEE` | `VIEW_TEACHERS`, `VIEW_TEACHER` |
| `TEACHER` | `VIEW_ONLY_TEACHER` (own profile only), `UPLOAD_OWN_AMKA_FILE` |

---

## 5. Security design

### 5.1 Authorization

Endpoints are protected by **authorities** (`hasAuthority`) rather than roles, so permissions can change without touching code.
"Own resource" rules (a teacher reads or uploads only for their own profile, a user changes only their own password) are
enforced with `@PreAuthorize` and the `SecurityService` ownership checks, which prevents IDOR attacks.

### 5.2 User lifecycle: temporary password and forced change

```mermaid
sequenceDiagram
    participant A as Admin
    participant API as EduApp API
    participant DB as PostgreSQL
    participant Mail as SMTP (Mailpit)
    participant U as New user
    A->>API: POST /api/v1/users (username, role, email)
    API->>DB: save user (BCrypt temp password, must_change_password=true, expiry)
    API-->>Mail: after commit: email with temporary password (async)
    U->>API: POST /auth/authenticate (temp password)
    API-->>U: token + mustChangePassword=true
    U->>API: any other endpoint
    API-->>U: 403 PASSWORD_CHANGE_REQUIRED
    U->>API: PUT /users/{uuid}/password
    API->>DB: new BCrypt hash, flag cleared, audit log row
    API-->>Mail: confirmation email (never contains a password)
```

- The administrator never sets or learns a final password.
- Emails are sent **after the transaction commits** (`@TransactionalEventListener`) and asynchronously, so a mail failure can never roll back or block the business operation.
- Password rules: 8 to 72 characters (BCrypt limit), upper case, lower case, digit and special character; the new password must differ from the old one.
- An administrator can issue a new temporary password with `POST /users/{uuid}/reset-password`; the action is written to `audit_logs` (actor uuid, action, target uuid).

### 5.3 Account lockout

- Only failed **password** (and failed **MFA code**) attempts count, and they share one counter.
- After 5 consecutive failures the account is locked for 15 minutes (`ACCOUNT_LOCKED`); even the correct password is then refused.
- A fully successful login resets the counter. A correct password alone does **not** reset it when MFA is enabled, so an attacker cannot reset the counter by alternating correct password and wrong codes.
- An unknown username and a wrong password return the **same** response (no user enumeration).
- Failure recording is deliberately outside the caller's transaction, so a rollback cannot erase the failure count.

### 5.4 Multi-factor authentication (TOTP)

**Enrollment** (authenticated user, own account only; the username comes from the JWT, never from the URL):

1. `POST /api/v1/mfa/setup` generates a secret, stores it **encrypted** with `mfaEnabled=false`, and returns the secret and a QR code (data URI) once. A second call while MFA is enabled returns `409`, so a stolen JWT cannot replace the secret.
2. `POST /api/v1/mfa/confirm` verifies the first 6-digit code and only then enables MFA.

**Login with MFA is a two-step flow:**

```mermaid
sequenceDiagram
    participant U as User
    participant API as EduApp API
    U->>API: POST /auth/authenticate (username, password)
    API-->>U: mfaRequired=true, token=null, mfaToken (JWT type=mfa, 5 min)
    U->>API: POST /auth/mfa/verify (mfaToken, 6-digit code)
    API->>API: check token type, lock status, TOTP code
    API-->>U: access token (JWT type=access)
```

- Tokens carry a `type` claim. `JwtAuthenticationFilter` accepts only `access` tokens, so the temporary MFA token is useless as a Bearer token; conversely, `/mfa/verify` accepts only `mfa` tokens.
- TOTP secrets cannot be hashed (the server needs the plaintext to verify codes), so they are encrypted with **AES-256-GCM** using a random 12-byte IV per encryption (stored as Base64 of IV + ciphertext). The key is supplied through the `MFA_ENCRYPTION_KEY` environment variable and the application refuses to start without a valid 32-byte key.

### 5.5 Privacy and secrets

- No AMKA, VAT, identity numbers, passwords or email addresses in logs or exception messages; users are logged by `uuid`.
- DTOs carrying secrets or tokens override `toString()` to mask them.
- Secrets are never committed: `.env` is git-ignored, `application*.properties` contain only `${PLACEHOLDER}` references, and the test profile uses obviously fake values. `.env.example` documents the required variables without values.
- Required secrets are injected without defaults, so a missing secret makes startup fail instead of silently using an insecure value.

---

## 6. REST API

Base path `/api/v1`. Interactive documentation: `http://localhost:8080/swagger-ui.html`.
"Authority" is the required capability; **public** endpoints need no token.

### Authentication

| Method | Path | Access | Description |
|---|---|---|---|
| POST | `/auth/authenticate` | public | Login step 1. Returns an access token, or `mfaRequired=true` and a temporary `mfaToken` |
| POST | `/auth/mfa/verify` | public (needs `mfaToken`) | Login step 2. Verifies the 6-digit code, returns the access token |

### MFA

| Method | Path | Access | Description |
|---|---|---|---|
| POST | `/mfa/setup` | authenticated | Starts enrollment, returns secret and QR code |
| POST | `/mfa/confirm` | authenticated | Confirms enrollment with the first code (204) |

### Users

| Method | Path | Authority | Description |
|---|---|---|---|
| POST | `/users` | `MANAGE_USERS` | Create a user; a temporary password is emailed |
| GET | `/users/{uuid}` | `VIEW_USER` | Get a user |
| PUT | `/users/{uuid}/password` | own account | Change own password (allowed while a change is required) |
| POST | `/users/{uuid}/reset-password` | `RESET_USER_PASSWORD` | Issue a new temporary password |

### Teachers

| Method | Path | Authority | Description |
|---|---|---|---|
| POST | `/teachers` | public | Register a teacher with personal information and a user account |
| POST | `/teachers/{uuid}/amka-file` | `UPLOAD_OWN_AMKA_FILE` (own profile) | Upload AMKA document (PDF/PNG/JPEG, max 5 MB) |
| PUT | `/teachers/{uuid}` | `EDIT_TEACHER` | Update a teacher |
| GET | `/teachers` | `VIEW_TEACHERS` | Filtered, paginated list (`uuid`, `vat`, `amka`, `lastname`, `region`, `deleted`, `page`, `size`) |
| GET | `/teachers/{uuid}` | `VIEW_TEACHER` or `VIEW_ONLY_TEACHER` (own) | Get a teacher |
| DELETE | `/teachers/{uuid}` | `DELETE_TEACHER` | Soft delete, returns the deleted teacher |

### Reports

| Method | Path | Authority | Description |
|---|---|---|---|
| POST | `/eligible/report` | `VIEW_TEACHER_REPORT` | Starts asynchronous report generation, returns `202` and a `jobId` |
| GET | `/eligible/report/{jobId}` | `VIEW_TEACHER_REPORT` | Job status (`IN_PROGRESS`, `COMPLETED`, `FAILED`) and data |

### File upload safeguards

Content type is detected with Apache Tika (not trusted from the client), checked against a whitelist (`AllowedFileType`),
the extension is derived from the detected type, the path is resolved safely (no path traversal), the size is limited to 5 MB
and empty files are rejected.

---

## 7. Error handling

All errors share one JSON shape produced by the global `ErrorHandler`.

```json
{ "code": "ACCOUNT_LOCKED", "description": "User account is locked" }
```

Validation errors return `400` with a per-field map. Error codes returned by the security layer:

| Code | HTTP | Meaning |
|---|---|---|
| `INVALID_CREDENTIALS` | 401 | Wrong username/password or wrong MFA code (same message for unknown users) |
| `ACCOUNT_LOCKED` | 401 | Too many failed attempts |
| `INVALID_TOKEN` / `TOKEN_EXPIRED` | 401 | Bad, wrong-type or expired JWT |
| `PASSWORD_CHANGE_REQUIRED` | 403 | The user must change the temporary password first |
| `ACCESS_DENIED` | 403 | Missing authority |

Other responses: `404` entity not found, `409` already exists / data integrity, `500` for unexpected errors (without
internal details).

---

## 8. Configuration

Configuration is split by purpose: `application.properties` holds common settings, `application-dev.properties` holds
dev-only settings and loads `.env`. Secrets live only in `.env`.

| Variable | Required | Default | Description |
|---|---|---|---|
| `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | yes | | Database connection |
| `JWT_SECRET_KEY` | yes | | JWT signing key (long random Base64 string) |
| `MFA_ENCRYPTION_KEY` | yes | | Base64 of exactly 32 bytes, AES-256 key for TOTP secrets |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_FROM` | yes | | SMTP settings (Mailpit in development) |
| `ADMIN_USERNAME`, `ADMIN_EMAIL` | yes | | First administrator, created on first startup |
| `UPLOAD_DIR` | no | `uploads/` | Directory for uploaded files |
| `TEMP_PASSWORD_VALIDITY_HOURS` | no | `24` | Temporary password lifetime |
| `MAX_UNSUCCESSFUL_ATTEMPTS` | no | `5` | Failed logins before lockout |
| `LOCK_DURATION_IN_MINS` | no | `15` | Lock duration |
| `MFA_TOKEN_VALIDITY_MINUTES` | no | `5` | Lifetime of the temporary MFA token |

The JWT lifetime is set in `application.properties` (`app.security.jwt-expiration`, 3 hours).

---

## 9. Running the project locally

**Prerequisites:** JDK 21, Docker Desktop.

1. **Create `.env`** from the template and fill in the values:

   ```bash
   cp .env.example .env
   ```

   Generate strong keys (never reuse the example values):

   ```bash
   openssl rand -base64 32   # use for MFA_ENCRYPTION_KEY and, separately, for JWT_SECRET_KEY
   ```

2. **Start PostgreSQL and Mailpit:**

   ```bash
   docker compose up -d
   ```

   PostgreSQL is exposed on port `5434`, Mailpit SMTP on `1025` and its web UI on `http://localhost:8025`.

3. **Start the application** (profile `dev` is the default; Flyway applies all migrations automatically):

   ```bash
   ./gradlew bootRun
   ```

4. **First administrator.** On first startup the application creates the administrator from `ADMIN_USERNAME` / `ADMIN_EMAIL`
   with a generated temporary password that is printed **once** in the startup log. Log in, then change it
   (the account is flagged `mustChangePassword`).

5. Open **Swagger UI** at `http://localhost:8080/swagger-ui.html`, authenticate through `POST /api/v1/auth/authenticate`
   and paste the token into **Authorize**. Emails sent by the application appear in Mailpit.

**Build and test:**

```bash
./gradlew build     # compiles and runs all tests (Docker must be running)
```

---

## 10. Testing

Tests run with the `test` profile (fake values only) against a real PostgreSQL 18 started by **Testcontainers**, with the
real Flyway migrations and the real Spring Security filter chain. The mail sender is mocked. TOTP codes are computed inside
the tests, so no phone is needed.

`AuthSecurityIntegrationTest` (20 scenarios) and `EduAppApplicationTests` (context loads against a migrated database):
**21 / 21 passing.**

| # | Area | Scenario |
|---|---|---|
| 1 | Password | A user flagged `mustChangePassword` can log in but every other endpoint returns `403 PASSWORD_CHANGE_REQUIRED` |
| 2 | Password | Same password and weak password are rejected (400), a valid change succeeds (204), the old password stops working |
| 3 | Authorization | A user cannot change another user's password (IDOR) |
| 4 | Authorization | No token and garbage token return 401; an `EMPLOYEE` cannot reset passwords (403) |
| 5 | Lockout | Five wrong passwords lock the account; even the correct password then returns `ACCOUNT_LOCKED` |
| 6 | Lockout | A successful login resets the counter (4 failures + success + 4 failures does not lock) |
| 7 | Lockout | An expired lock allows login again |
| 8 | Lockout | Unknown username and wrong password return identical responses (no user enumeration) |
| 9 | MFA enrollment | `setup` stores the secret encrypted and keeps MFA disabled; wrong or malformed code is rejected; correct code returns 204; a second `setup` returns 409 and the secret is unchanged |
| 10 | MFA enrollment | `confirm` without `setup` returns 400; MFA endpoints without token return 401 |
| 11 | MFA login | Step 1 returns no access token; step 2 with a valid code returns a working JWT |
| 12 | MFA login | The temporary MFA token is rejected as a Bearer token on every endpoint |
| 13 | MFA login | A normal access token is rejected by `/auth/mfa/verify` (token type is enforced) |
| 14 | MFA login | Garbage tokens, empty/short/non-numeric codes, malformed JSON and `{}` return 4xx, never 500 |
| 15 | MFA lockout | Wrong MFA codes feed the same lockout counter; after five, even the correct code is refused |
| 16 | MFA lockout | Repeating the password step does not reset the counter (4 wrong codes + new password login + 1 wrong code locks) |
| 17 | MFA lockout | A correct MFA login resets the counter |
| 18 | MFA login | A token of user A combined with the code of user B is refused |
| 19 | MFA login | A forged MFA token for a user without MFA is refused |
| 20 | MFA login | An MFA user that must change the password is still restricted after step 2 |

In addition, a manual end-to-end smoke test was performed through Swagger UI with a real phone and Mailpit: user creation,
temporary password email, forced change, confirmation email without any password, MFA enrollment by QR code, two-step
login, rejection of the MFA token as Bearer, encrypted `totp_secret` in the database and audit rows containing only uuids.

---

## 11. Engineering decisions

| Decision | Reason |
|---|---|
| Authorities instead of roles | Fine-grained permissions without code changes |
| Temporary password sent by email, forced change | The administrator never knows a final password |
| Emails sent after commit and asynchronously | Mail problems cannot roll back or slow the business transaction |
| Typed JWTs (`access` / `mfa`) | A half-authenticated token can never act as a full session |
| TOTP secret encrypted (AES-GCM), not hashed | The server must read the secret to verify codes; random IV per encryption |
| MFA enrollment only for the caller's own account | No uuid in the URL, no way to enable or replace MFA for someone else |
| `setup` refuses when MFA is already enabled | A stolen JWT cannot swap the authenticator |
| One shared lockout counter for passwords and MFA codes | Closes the "alternate correct password and wrong codes" bypass |
| Lockout bookkeeping not inside the caller's transaction | A rollback must not erase failure counts |
| `ddl-auto=validate` plus append-only Flyway | The schema changes only through reviewed migrations |
| Secrets without defaults, fake values in the test profile | Startup fails loudly instead of using insecure defaults; tests never touch real secrets |
| Uuid in logs, never personal data | Privacy by design (GDPR) |
| Checked domain exceptions translated centrally | Explicit error paths and a uniform error contract |
| `anyRequest().authenticated()` as the last rule | Deny by default: a forgotten endpoint is never public |

---

## 12. Known limitations and roadmap

- **No recovery codes and no administrator MFA reset.** A user who loses the authenticator device cannot log in. Planned: one-time recovery codes stored as hashes (new table, migration V13) and an audited admin reset.
- **No TOTP replay protection:** the same 6-digit code can be reused inside its 30-second window.
- **Swagger UI is enabled.** Before any production deployment set `springdoc.api-docs.enabled=false` and `springdoc.swagger-ui.enabled=false`.
- The administrator bootstrap prints its temporary password in the log (acceptable for development only).
- The `totp` library (1.7.1) has not had a release since 2020; it is limited to code generation and verification.
- Planned: `MFA_ENABLED` audit action, HTTPS termination / reverse proxy configuration, containerized application image.
