# Phase 6 — Global Exception Handling

**Goal:** Every error returns the same structured JSON envelope; no stack traces or internal details leak to clients.

> Unfamiliar annotation or class? See [`glossary.md`](glossary.md).

**Result:** Every error from the API, whether it comes from our services, from Spring MVC itself or from the security filters, now has one body: `timestamp`, `status`, `error`, `message`, `path`, plus `fieldErrors` for validation failures. The three Phase 5 gaps are closed: an unknown `?sort=` is a 400 (and each list endpoint allows only a fixed set of sort fields), a unique-constraint race is a 409, and unexpected exceptions are a 500 with a fixed message, logged on the server. `./mvnw test` passes 90 tests (12 new integration tests, 3 new unit tests, 75 from earlier phases).

---

## 1. Files added or changed

| File | Purpose |
|---|---|
| `dto/ErrorResponse.java` | The error envelope (record), with a nested `FieldError` record. |
| `exception/GlobalExceptionHandler.java` | `@RestControllerAdvice`: turns every exception from a controller into an `ErrorResponse`. |
| `security/SecurityErrorHandler.java` | Writes the same envelope for 401/403 raised by the security filters. |
| `config/SecurityConfig.java` | Uses `SecurityErrorHandler` as entry point and access-denied handler (was `HttpStatusEntryPoint`). |
| `exception/InvalidSortException.java` | New: `?sort=` field not allowed (400). |
| `controller/SortFields.java` | The sort whitelist check. |
| `controller/ProjectController`, `TaskController`, `UserController` | Each declares its `SORT_FIELDS` and checks the `Pageable` against them. |
| `exception/ResourceNotFoundException`, `DuplicateResourceException`, `InvalidReferenceException`, `OperationNotAllowedException` | `@ResponseStatus` removed: the handler decides every status now. |
| `test/.../exception/ErrorResponseIntegrationTest.java` | 12 HTTP-level tests, one per kind of error. |
| `test/.../exception/GlobalExceptionHandlerTest.java` | 3 unit tests for cases the API can't trigger on demand. |

---

## 2. The envelope

```json
{
  "timestamp": "2026-12-31T10:15:30.123456Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/projects",
  "fieldErrors": [
    { "field": "name", "message": "must not be blank" }
  ]
}
```

- `error` is the standard name of the status ("Not Found" for 404), taken from `HttpStatus`.
- `fieldErrors` is only present for `@Valid` failures (`@JsonInclude(NON_EMPTY)`).
- `ErrorResponse.of(status, message, path)` is the one place that builds it; both handlers below use it.

---

## 3. Two places errors come from

```
request ──► security filters ──► DispatcherServlet ──► controller ──► service
               │                                          ▲
               │ 401 / 403                                │ any exception thrown here or below
               ▼                                          │
       SecurityErrorHandler                     GlobalExceptionHandler
```

An exception can only be caught by the code that called the code throwing it. The `@RestControllerAdvice` is called by Spring MVC's `DispatcherServlet` around controllers, so it sees everything thrown by controllers, services and repositories. It does **not** see what the security filters do: they run earlier and answer "no token" (401) or "wrong role" (403) themselves. Spring Security has its own hooks for those two cases (`AuthenticationEntryPoint`, `AccessDeniedHandler`). `SecurityErrorHandler` implements both and writes the same `ErrorResponse` with Spring Boot's `JsonMapper`.

### 3.1 `GlobalExceptionHandler`

| Exception | Status | Message |
|---|---|---|
| `ResourceNotFoundException` | 404 | "Project with id [...] not found" |
| `InvalidReferenceException`, `InvalidSortException` | 400 | the exception's message |
| `PropertyReferenceException` (Spring Data) | 400 | "Unknown property 'x'" |
| `DuplicateResourceException`, `OperationNotAllowedException` | 409 | the exception's message |
| `DataIntegrityViolationException` | 409 | fixed text; the database's message is only logged |
| `AuthenticationException` (wrong password at login, bad refresh token) | 401 | the exception's message |
| `AccessDeniedException` (none thrown in controllers yet) | 403 | "Access denied" |
| `MethodArgumentNotValidException` (`@Valid`) | 400 | "Validation failed" + `fieldErrors` |
| Spring MVC's own exceptions (malformed JSON, non-UUID id, unknown URL, wrong method, ...) | 400 / 404 / 405 ... | Spring's short `detail`, e.g. "Failed to read request" |
| anything else | 500 | "Unexpected error"; full stack trace in the log |

Spring picks the handler whose exception type is **closest** to the thrown one. A `ResourceNotFoundException` is also an `Exception`, but the dedicated handler wins, so the catch-all only gets real surprises.

### 3.2 Why extend `ResponseEntityExceptionHandler`

A bare `@ExceptionHandler(Exception.class)` would also catch Spring MVC's own exceptions and turn every one of them into a 500: malformed JSON, `/api/tasks/not-a-uuid`, unknown URLs, `PATCH` on a `GET`-only path. These are client mistakes with well-known statuses. `ResponseEntityExceptionHandler` already maps about 20 of them correctly, and routes them all through one method, `handleExceptionInternal`. We override that method to keep the status and swap Spring's `ProblemDetail` body for our envelope. For any 5xx among them it uses the fixed "Unexpected error" text too.

### 3.3 Login failures needed their own handler

Before this phase, a `BadCredentialsException` thrown by `AuthService.login` left the controller, reached Spring Security's filters, and became a 401. Once a catch-all `Exception` handler exists, the advice catches it first, and without the `AuthenticationException` handler a wrong password would have become a **500**. The same goes for `InvalidTokenException` from `/api/auth/refresh`. The `wrongPasswordIs401` test guards this.

---

## 4. Sort whitelist

Each list endpoint now lists its sortable fields:

| Endpoint | Allowed `sort` |
|---|---|
| `GET /api/projects` | `name`, `createdAt`, `updatedAt` |
| `GET /api/projects/{id}/tasks` | `title`, `status`, `createdAt`, `updatedAt` |
| `GET /api/users` | `email`, `role`, `createdAt`, `updatedAt` |

`SortFields.allowOnly(pageable, SORT_FIELDS)` checks each `Sort.Order` and throws `InvalidSortException` otherwise: `400 "Cannot sort by 'foo'. Allowed: name, createdAt, updatedAt"`.

Why a whitelist rather than only mapping `PropertyReferenceException` to 400: Spring Data happily sorts by **any** entity property. `?sort=passwordHash` was accepted, and the order of the results leaks how users' hashes compare. Internal fields like `organizationId` and `createdBy` were sortable too. The `PropertyReferenceException` handler stays as a safety net, in case a future endpoint forgets the check.

The whitelist is checked in the controller, not the service, because `?sort=` names are part of the HTTP API, like `@PageableDefault`. The default sort (`createdAt`) passes through the same check, so it must always be in the list.

---

## 5. The duplicate-email race

`UserService.createInOrganization` checks `existsByEmail` and then inserts. Two simultaneous requests can both pass the check; the database's unique constraint on `users.email` then rejects the second insert. Spring wraps that as a `DataIntegrityViolationException`, usually thrown at commit time, which is still inside the controller call. It's mapped to **409 "The request conflicts with existing data"**. The database message (which names the table and constraint) is logged at WARN, not returned.

This is tested by calling the handler directly (`GlobalExceptionHandlerTest`), not by an actual race: two truly simultaneous requests can't be produced reliably in a test.

---

## 6. Tests

`ErrorResponseIntegrationTest` (MockMvc + Postgres) checks the full envelope through a shared `expectEnvelope(result, status, error, path)` helper:

| Test | Shows |
|---|---|
| `notFoundHasTheEnvelope` | 404 from a service; no `fieldErrors` key |
| `validationErrorsListEachField` | 400 with `fieldErrors[0].field == "name"` |
| `malformedJsonIs400WithoutParserDetails` | Spring MVC exception, our body, no Jackson internals |
| `nonUuidIdIs400` | type-conversion failure in the path |
| `unknownSortFieldIs400AndNamesTheAllowedOnes` / `usersCannotBeSortedByPasswordHash` | the whitelist |
| `allowedSortFieldsStillWork` | the whitelist doesn't block valid sorts (incl. the defaults) |
| `missingOrInvalidTokenIs401FromTheSecurityFilters` | `SecurityErrorHandler` 401 |
| `wrongPasswordIs401` | §3.3 |
| `wrongRoleIs403FromTheSecurityFilters` | `SecurityErrorHandler` 403 |
| `duplicateEmailIs409` | 409 from a service |
| `unknownUrlIs404AndWrongMethodIs405` | Spring MVC's 404 / 405 |

`GlobalExceptionHandlerTest` (plain unit test, `new GlobalExceptionHandler()` + `MockHttpServletRequest`): constraint violation → 409 without the constraint name; `PropertyReferenceException` → 400; unexpected exception → 500 "Unexpected error", not its message. The stack trace printed during `./mvnw test` comes from this last test: it is the catch-all logging, as intended.

---

## 7. Where we changed the plan

| Plan | What we did | Why |
|---|---|---|
| `AccessDeniedException` (403) for cross-tenant access | No new exception; another tenant's resource stays a **404** | Decided in Phase 4: a 403 would confirm the id exists in another organization. Spring Security's own `AccessDeniedException` covers the role-based 403s. |
| `InvalidTokenException` (401) | Already existed since Phase 3 (it extends Spring Security's `AuthenticationException`) | Handled by the `AuthenticationException` handler. |
| One `@ExceptionHandler` per custom exception + catch-all | Same, but the class extends `ResponseEntityExceptionHandler` | §3.2: otherwise Spring's own 4xx errors would become 500s. |
| (not in plan) | Error body for 401/403 from the security filters | The advice can't see them (§3), and the deliverable says *every* error is JSON. |
| (not in plan) | Sort whitelist, `@ResponseStatus` removed from exceptions | Phase 5 gaps; one place decides each status. |

---

## 8. Known gaps (for later)

1. Errors that never reach Spring MVC or Spring Security, e.g. a servlet-level failure, still go through Spring Boot's `/error` page. That body has nearly the same fields, but its `message` is empty and there is no `fieldErrors`. In practice nothing in this API takes that path.
2. Unknown fields in a JSON body are silently ignored (Jackson's default), not rejected.
3. Still open from Phase 5: no "change my password" endpoint for admin-created users; the Mockito dynamic-agent warning (fix via a Surefire `-javaagent` argLine).

---

## 9. Verification

```bash
docker compose up -d
./mvnw test                                        # 90 tests, 0 failures
./mvnw test -Dtest='ErrorResponseIntegrationTest,GlobalExceptionHandlerTest'   # just this phase's tests
```

By hand, with the app running (`./mvnw spring-boot:run`):

```bash
curl -s localhost:8080/api/projects                 # 401 envelope
curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{"email":"x"}'
                                                    # 400 with fieldErrors for email and password
```

---

## 10. Next: Phase 7 (integration tests with Testcontainers)

Much of Phase 7's list already exists: `AbstractIntegrationTest`, auth flow, CRUD, cross-tenant isolation (including the cross-tenant assignee 400) and RBAC tests from Phases 3–6. Phase 7 should compare `implementation_plan.md` Phase 7 against the existing tests, fill whatever gaps remain, and can now assert error **bodies**, not just statuses.
