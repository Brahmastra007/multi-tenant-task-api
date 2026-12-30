# Phase 5 — API Controllers & DTOs

**Goal:** REST endpoints that accept validated request DTOs and return response DTOs, on top of the Phase 4 services.

> Unfamiliar annotation or class? See [`glossary.md`](glossary.md).

**Result:** `ProjectController`, `TaskController` and `UserController` expose the full API, including `POST /api/users` so admins can add MANAGER and USER members. Responses are records mapped by MapStruct: no entity, password hash or organization id ever reaches the client. Lists are paginated, and Swagger UI at `/swagger-ui.html` lists every endpoint and has an **Authorize** button for the JWT. `./mvnw test` passes 75 tests (2 new unit tests, 20 new integration tests, 53 from earlier phases).

---

## 1. Files added or changed

| File | Purpose |
|---|---|
| `controller/ProjectController.java` | `GET/POST /api/projects`, `GET/PUT/DELETE /api/projects/{id}`. |
| `controller/TaskController.java` | `GET/POST /api/projects/{projectId}/tasks`, `GET/PUT/DELETE /api/tasks/{id}`. |
| `controller/UserController.java` | `GET/POST /api/users`, `DELETE /api/users/{id}` (ADMIN only). |
| `controller/AuthController.java` | Empty `@SecurityRequirements`: the API docs mark the auth endpoints as public. |
| `dto/ProjectResponse`, `TaskResponse`, `UserResponse` | What the API returns. |
| `dto/PaginatedResponse.java` | Generic page wrapper for every list endpoint. |
| `dto/CreateUserRequest.java` | Body of `POST /api/users`: email, initial password, role. |
| `mapper/ProjectMapper`, `TaskMapper`, `UserMapper` | MapStruct interfaces, entity → response DTO. |
| `service/UserService.java` | New `create(request)`; user creation (`createInOrganization`) and `normalizeEmail` moved here. |
| `service/AuthService.java` | `register` now calls `UserService.createInOrganization`; no `PasswordEncoder` of its own. |
| `config/OpenApiConfig.java` | Bearer JWT scheme for the OpenAPI docs / Swagger UI. |
| `application.yaml` | `spring.data.web.pageable.max-page-size: 100`. |
| `test/.../AbstractIntegrationTest.java` | Shared base for HTTP-level tests (MockMvc + Postgres) with helpers. |
| `test/.../controller/*ControllerIntegrationTest.java` | 19 endpoint tests. |
| `test/.../config/OpenApiDocsIntegrationTest.java` | Checks the generated API description. |
| `test/.../service/UserServiceTest.java` | 2 tests for `create`. |

---

## 2. Endpoints

| Method & path | Role | Success | Notable errors |
|---|---|---|---|
| `GET /api/projects?page&size&sort` | any | 200 page | |
| `POST /api/projects` | any | 201 | 400 invalid body |
| `GET /api/projects/{id}` | any | 200 | 404 (also another tenant's), 400 malformed id |
| `PUT /api/projects/{id}` | any | 200 | 400, 404 |
| `DELETE /api/projects/{id}` | ADMIN, MANAGER | 204 | 403, 404 |
| `GET /api/projects/{projectId}/tasks` | any | 200 page | 404 project not yours |
| `POST /api/projects/{projectId}/tasks` | any | 201 (status `TODO`) | 400 invalid / cross-tenant assignee, 404 project |
| `GET /api/tasks/{id}` | any | 200 | 404 |
| `PUT /api/tasks/{id}` | any | 200 | 400 (missing status, unknown status, cross-tenant assignee), 404 |
| `DELETE /api/tasks/{id}` | ADMIN, MANAGER | 204 | 403, 404 |
| `GET /api/users` | ADMIN | 200 page | 403 |
| `POST /api/users` | ADMIN | 201 | 400, 403, 409 email taken (in any org) |
| `DELETE /api/users/{id}` | ADMIN | 204 | 403, 404, 409 deleting yourself |

The 403s come from `SecurityConfig` (Phase 3), the 404/400/409s from the services (Phase 4) via the `@ResponseStatus` on our exceptions. The controllers contain no checks of their own.

### 2.1 The controller pattern

```java
@PutMapping("/{id}")
public ProjectResponse update(@PathVariable UUID id, @Valid @RequestBody ProjectRequest request) {
    return projectMapper.toResponse(projectService.update(id, request));
}
```

1. **Read** the URL (`@PathVariable`), query (`Pageable`) and body (`@Valid @RequestBody`). `@Valid` activates the rules written on the DTOs in Phase 4, so invalid input gets 400 before the service runs.
2. **Call one service method.** Tenant checks and business rules live there.
3. **Map** the returned entity to a response DTO.

Status codes: create → `@ResponseStatus(CREATED)` (201), delete → `@ResponseStatus(NO_CONTENT)` (204, empty body), everything else 200.

### 2.2 Pagination

`GET /api/projects?page=1&size=10&sort=name,asc` → Spring Data builds the `Pageable`. Defaults come from `@PageableDefault(size = 20, sort = "createdAt", direction = DESC)`: newest first. A fixed order matters, because without `ORDER BY` Postgres may return rows in a different order on each query, and items could repeat or vanish between pages. `?size=` above 100 is reduced to 100.

```json
{ "content": [ ... ], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3 }
```

We return our own `PaginatedResponse` instead of Spring's `Page`: `Page`'s JSON is an internal detail of `PageImpl` (with nested `pageable`/`sort` objects) and Spring Data warns against serializing it.

---

## 3. Response DTOs and lazy loading

**Why not return entities?** An entity carries everything in its table. `User` would send its `passwordHash`, every response would include `organizationId`, and Jackson would touch lazy fields while writing JSON. A response DTO is a short list of fields we chose to expose.

**`LazyInitializationException`, the trap `TaskResponse` avoids.** `Task.project` and `Task.assignee` are `LAZY`: after loading a task, each holds a **proxy** that knows only its id (from the `project_id` / `assignee_id` column). Reading any other field makes the proxy run a `SELECT`, which needs an open Hibernate session. That session belongs to the service's transaction:

```
Controller.get(id)
 ├─ taskService.findById(id)      ← @Transactional: session opens
 │     SELECT * FROM tasks ...      task.project = proxy (id only)
 │                                ← returns: commit, session CLOSED
 └─ taskMapper.toResponse(task)   ← no session any more
       task.getProject().getId()    → OK, the proxy already knows it
       task.getProject().getName()  → needs SQL → LazyInitializationException → 500
```

`open-in-view: false` (Phase 1) is why the session isn't kept open for the whole request. Keeping it open would make this "work", but it holds a connection for the entire request and hides N+1 queries.

So `TaskResponse` has `projectId` and `assigneeId`, never nested objects. The test `taskLoadedInNewRequestMapsLazyProjectAndAssigneeIds` guards this. If a response ever needs, say, the assignee's email, load it in the query (`JOIN FETCH` / `@EntityGraph`) or map inside the transaction. Don't switch open-in-view back on.

### 3.1 MapStruct

```java
@Mapper(componentModel = SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface TaskMapper {
    @Mapping(target = "projectId", source = "project.id")
    @Mapping(target = "assigneeId", source = "assignee.id")
    TaskResponse toResponse(Task task);
}
```

At compile time MapStruct writes `TaskMapperImpl` (see `target/generated-sources/annotations`): plain getter calls, a null check for `assignee`, then the record's constructor. `componentModel = SPRING` makes it a bean. `unmappedTargetPolicy = ERROR` fails the build if a response field has no source, so a new field can't silently become `null`. Entity fields with no response counterpart (`passwordHash`) are simply not copied.

---

## 4. Adding users: `POST /api/users`

Registration only ever created ADMINs of new organizations, so MANAGER and USER couldn't be created through the API (the gap noted at the end of Phase 4). Now an admin can add members:

```json
POST /api/users   { "email": "dev@acme.example", "password": "initial-pass", "role": "USER" }
```

- The new user joins the **admin's** organization (`TenantContext.get()`); the body has no org id.
- Emails are globally unique, because login is by email alone, so an email used in *any* org gets 409.
- The admin passes the initial password on. A "change my password" endpoint doesn't exist yet.

**Refactor:** `AuthService.register` and `UserService.create` both need "normalize email, reject duplicates, hash password, save". That code now lives once, in `UserService.createInOrganization(orgId, email, password, role)`. It's **package-private** (no modifier), so `AuthService` (same package) can call it with the new organization's id, while controllers can only use `create(request)`, which takes the org from the tenant context. `normalizeEmail` moved along, so login, registration and admin-created users all lowercase emails the same way.

---

## 5. Swagger UI and `OpenApiConfig`

springdoc generates the OpenAPI document (`/v3/api-docs`) from the controllers, and Swagger UI (`/swagger-ui.html`) displays it. Two separate concerns:

| | Controls | Without it |
|---|---|---|
| `permitAll()` for `/swagger-ui/**`, `/v3/api-docs/**` in `SecurityConfig` | Who may load the **docs page** | The page itself gives 401 |
| `@SecurityScheme` + `@SecurityRequirement` in `OpenApiConfig` | How Swagger UI **calls the API** | Page loads, but "Try it out" on `/api/**` gets 401: no Authorize button, no header sent |

springdoc can see `@GetMapping`, but not our `JwtAuthenticationFilter`, so we have to declare the Bearer scheme ourselves. The empty `@SecurityRequirements` on `AuthController` marks login/register/refresh as needing no token. These annotations are documentation; access is still decided only by `SecurityConfig`.

`@ParameterObject` on `Pageable` shows `page`, `size` and `sort` as three query parameters instead of a JSON object.

**Try it:** `docker compose up -d`, `./mvnw spring-boot:run`, open http://localhost:8080/swagger-ui.html, call `POST /api/auth/register`, copy `accessToken` into **Authorize**, then use the other endpoints.

---

## 6. Tests

`AbstractIntegrationTest` holds the shared setup (`@SpringBootTest`, MockMvc, Postgres) and helpers: `registerNewOrganization()`, `login(...)`, `createProject(...)`, and `as(user, request[, json])` to add the Bearer token. All subclasses have the same configuration, so Spring builds **one** context and starts **one** container for all of them (test context caching). The database is shared, so every test registers its own organization.

| Test class | Covers |
|---|---|
| `ProjectControllerIntegrationTest` (6) | 201 with trimmed name, `createdBy`, no `organizationId`; pagination metadata and newest-first order across 2 pages; `size=500` → 100; PUT clears a missing description; DELETE 204 then 404; blank name and malformed id → 400; other org → 404 on get/put/delete and an empty list. |
| `TaskControllerIntegrationTest` (7) | 201 as `TODO` with ids; **lazy ids readable in a new request** (get and list); status update and unassign; delete; cross-tenant assignee → 400; other org's project/task → 404; empty title, missing status, unknown status → 400. |
| `UserControllerIntegrationTest` (6) | Created MANAGER can **log in** with the right role and org; list scoped to org with no `passwordHash`; email from another org → 409; a real MANAGER gets 403 on list/create/delete; delete member 204, again 404, self 409; invalid email or role → 400. |
| `OpenApiDocsIntegrationTest` (1) | `/v3/api-docs` is public, lists the endpoints, declares `bearerAuth`, marks login as public, splits `Pageable`. |
| `UserServiceTest` (+2) | `create` uses the tenant's org, lowercases the email, hashes the password; duplicate email → nothing saved. |

`AuthSecurityIntegrationTest`: only a comment changed. A MANAGER deleting an unknown project still gets 404, now from `ProjectService` instead of "no controller".

---

## 7. Where we changed the plan

| Plan said | We did | Why |
|---|---|---|
| `CreateProjectRequest` | `ProjectRequest` (from Phase 4), for POST and PUT | Same fields for both. |
| `UserController`: `GET`, `DELETE` | Also `POST /api/users` | Otherwise MANAGER/USER accounts can't exist (decided at the start of this phase). |
| — | `OpenApiConfig` with the Bearer scheme | Without it Swagger UI can't call any protected endpoint. Full `@Operation`/`@Tag` docs stay in Phase 8. |
| — | `max-page-size: 100`, default sort `createdAt DESC` | Bounded, stable pages. |
| `AbstractIntegrationTest` (Phase 7) | Created now, MockMvc instead of `TestRestTemplate` | Needed for this phase's tests; consistent with Phase 3's tests. |

---

## 8. Known gaps (for Phase 6 and later)

1. **Error bodies aren't uniform yet.** Statuses are right, but the JSON comes from Spring Boot's default `/error` handling (and MockMvc returns no body at all). Phase 6's `GlobalExceptionHandler` adds the envelope, including field-level validation messages.
2. **`?sort=` accepts any entity property.** An unknown name (`?sort=foo`) fails inside Spring Data with `PropertyReferenceException`, which is currently a 500 and should be a 400. Sorting users by `passwordHash` is also accepted. Phase 6 should map the exception to 400 and ideally allow only a fixed list of sort fields.
3. **Simultaneous duplicate emails.** Two requests with the same new email at the same moment can both pass `existsByEmail`. The database's unique constraint stops the second, but as a `DataIntegrityViolationException` (500). Phase 6 can map it to 409.
4. No "change my password" endpoint for users created by an admin.
5. The Mockito dynamic-agent warning from Phase 4 is still there.

---

## 9. Verification

```bash
docker compose up -d
./mvnw test                                        # 75 tests, 0 failures
./mvnw test -Dtest='*ControllerIntegrationTest'    # just this phase's endpoint tests
```

---

## 10. Next: Phase 6 (global exception handling)

`GlobalExceptionHandler` (`@RestControllerAdvice`) with one JSON error envelope (`timestamp`, `status`, `error`, `message`, `path`), field-level errors for `MethodArgumentNotValidException`, a catch-all 500 that leaks nothing, and the gaps in §8 (bad sort → 400, unique-constraint race → 409).
