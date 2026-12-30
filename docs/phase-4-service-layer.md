# Phase 4 — Service Layer & Business Logic

**Goal:** Transactional services that enforce tenant isolation and the business rules, before any controller exists.

> Unfamiliar annotation or class? See [`glossary.md`](glossary.md).

**Result:** `ProjectService`, `TaskService`, `UserService` and `OrganizationService` read the organization id **only** from `TenantContext`. Another tenant's project, task or user gives **404**, and a cross-tenant assignee in a request body gives **400**. Both are rejected before anything is written. `./mvnw test` passes 53 tests (27 new Mockito unit tests + the 26 from earlier phases).

---

## 1. Files added or changed

| File | Purpose |
|---|---|
| `service/OrganizationService.java` | `create(name)` (used by registration) and `getCurrent()`. |
| `service/ProjectService.java` | Create, list (paginated), get, update, delete, all for the current tenant. |
| `service/TaskService.java` | Same for tasks, plus the project and assignee tenant checks. |
| `service/UserService.java` | List and delete users of the current organization; no self-deletion. |
| `service/AuthService.java` | Now creates the organization through `OrganizationService`. |
| `security/CurrentUser.java` | Reads the logged-in `UserPrincipal` from `SecurityContextHolder`. |
| `config/JpaAuditingConfig.java` | Uses `CurrentUser.find()` instead of its own copy of that lookup. |
| `dto/ProjectRequest`, `CreateTaskRequest`, `UpdateTaskRequest` | Service inputs, with validation rules (checked once Phase 5 adds `@Valid`). |
| `exception/ResourceNotFoundException.java` | 404: no such id in your organization. |
| `exception/InvalidReferenceException.java` | 400: the body names something outside your organization. |
| `exception/OperationNotAllowedException.java` | 409: a business rule forbids it (deleting yourself). |
| `test/.../service/*ServiceTest.java` | Mockito unit tests for all four services. |

---

## 2. The key invariant: the tenant only comes from `TenantContext`

```
JwtAuthenticationFilter ── TenantContext.set(org from JWT)
        │
Controller (Phase 5) ── passes ids from the URL + DTO from the body (no org id in any DTO)
        │
Service ── orgId = TenantContext.get()
        │   findByIdAndOrganizationId(id, orgId)   → empty for other tenants → 404
        │   entity.setOrganizationId(orgId)        → on create only (column is updatable = false)
        ▼
Repository (only tenant-scoped methods exist, Phase 2)
```

The guarantee comes from three layers together:

1. **DTOs** have no `organizationId` field, so a client can't send one.
2. **Services** take the org id only from `TenantContext.get()`, which throws if it isn't set.
3. **Repositories** have no unscoped `findById`/`findAll`, so there's no method you could misuse.

The database's composite foreign keys (Phase 2) are a fourth, last-resort layer.

### 2.1 404 vs 400 vs 403

| Situation | Status | Why |
|---|---|---|
| `GET /api/projects/{id}` for another tenant's project | **404** | Same answer as a made-up id, so nobody can find out which ids exist in other organizations. A 403 would confirm "this exists, it's just not yours". |
| Create a task in another tenant's project (`projectId` in the URL) | **404** | Same reasoning: the URL names something you can't see. |
| `assigneeId` in the body is another tenant's user | **400** | The URL is fine, the input is invalid. Message is the same for "no such user" and "other tenant's user". |
| Admin deletes their own account | **409** | Valid request and allowed role, but it clashes with the current state. |
| `USER` role deletes a project | **403** | Role check in `SecurityConfig` (Phase 3); the service is never reached. |

The plan's Phase 6 lists an `AccessDeniedException` (403) for cross-tenant access. With 404 for cross-tenant ids we don't need it.

---

## 3. Inside the services

### 3.1 The `getOwned(id)` pattern

```java
private Project getOwned(UUID id) {
    return projectRepository.findByIdAndOrganizationId(id, TenantContext.get())
            .orElseThrow(() -> new ResourceNotFoundException("Project", id));
}
```

`findById`, `update` and `delete` all go through this one method, so the tenant check exists exactly once per service and can't be forgotten in one of them.

### 3.2 Transactions

- `@Transactional(readOnly = true)` on the **class** is the default for every method. Methods that write (`create`, `update`, `delete`) override it with `@Transactional`.
- **Dirty checking:** `update` has no `save()` call. The entity was loaded inside the transaction, so Hibernate tracks it and sends an `UPDATE` for changed fields at commit.
- **Joining:** `AuthService.register` (transactional) calls `OrganizationService.create` (transactional). The inner call joins the outer transaction (`Propagation.REQUIRED`), so if saving the user fails, the organization is rolled back too.
- **Validate before modifying:** `TaskService.update` checks the assignee *before* changing any field, so a rejected request leaves the entity untouched (the test checks this).

### 3.3 Deletes rely on the database

| Delete | What the database does (V1 migration) |
|---|---|
| Project | Its tasks are deleted (`ON DELETE CASCADE`). |
| User | Tasks assigned to them become unassigned (`ON DELETE SET NULL (assignee_id)`). |

No `@OneToMany` collections are needed, so the entities stay simple.

### 3.4 Rules per service

| Service | Rule |
|---|---|
| `ProjectService` | Names are trimmed. `PUT` replaces name **and** description (a missing description clears it). |
| `TaskService` | New tasks start as `TODO`. The project comes from the URL and can't be changed later. `update` replaces title, description, status and assignee; `assigneeId: null` unassigns. |
| `UserService` | Admin only (by URL in `SecurityConfig`). No self-deletion: whoever deletes is *another* admin, so every org always keeps at least one admin. |
| `OrganizationService` | No lookup by arbitrary id, only `getCurrent()`. |

---

## 4. Tests: Mockito unit tests

No Spring context and no database, so all 27 run in about 0.1 s. Each test:

1. sets `TenantContext` (and for `UserService`, a logged-in admin in `SecurityContextHolder`) in `@BeforeEach`, and clears it in `@AfterEach`;
2. programs the mocked repository: `when(repo.findByIdAndOrganizationId(id, ORG_A)).thenReturn(Optional.empty())` simulates "this id belongs to org B";
3. calls the service and checks the result, the exception, and with `verify(..., never())` that nothing was saved or deleted.

**Strict stubs** make the tests stronger than they look. If the service queried with the wrong org id, the stub `(id, ORG_A)` wouldn't match and Mockito would fail the test.

| Test class | Covers |
|---|---|
| `ProjectServiceTest` (9) | Org id from context on create; scoped list; own project found; other tenant's project → 404 on get/update/delete with nothing deleted; no tenant context → nothing queried. |
| `TaskServiceTest` (11) | Create sets org, project, assignee, `TODO`; no assignee → users not queried; **other tenant's project → 404, other tenant's assignee → 400, nothing saved**; listing another tenant's project → 404, tasks never queried; update replaces fields and can unassign; cross-tenant assignee on update → 400, task untouched; delete scoping. |
| `UserServiceTest` (4) | Scoped list; deleting a colleague; self-deletion → 409; other tenant's user → 404. |
| `OrganizationServiceTest` (3) | Name trimmed; `getCurrent` uses the context; fails without one. |

Entity ids are set with `ReflectionTestUtils.setField`, because Hibernate normally generates them and `BaseEntity` has no `setId` on purpose.

**Warning in the output:** `A Java agent has been loaded dynamically (byte-buddy-agent...)`. Mockito attaches itself to the JVM at runtime. It works today, but future JDKs will block it. The fix is to load Mockito as `-javaagent` via the Surefire `argLine` in `pom.xml` (not done yet).

---

## 5. Where we changed the plan

| Plan said | We did | Why |
|---|---|---|
| `OrganizationService.findById(id)` | `getCurrent()` | Looking up an arbitrary org id would break "the caller never chooses the tenant". |
| `UserService.register` / `loadUserByUsername` | Stay in `AuthService` / `DatabaseUserDetailsService` (Phase 3) | Already built. `UserService` got admin list/delete for Phase 5's `UserController`. |
| `TaskService.updateStatus(id, status)` | Part of `update(id, UpdateTaskRequest)` | Phase 5 only has `PUT /api/tasks/{id}`; a separate method would have no caller. |
| `CreateProjectRequest` (Phase 5) | `ProjectRequest` now, for create and update | Services need their inputs now; create and update have the same fields. |
| `AccessDeniedException` 403 for cross-tenant (Phase 6) | 404 `ResourceNotFoundException` | Doesn't reveal that the id exists in another tenant. |
| — | `InvalidReferenceException` (400), `OperationNotAllowedException` (409), `CurrentUser` | Cross-tenant assignee (Phase 7 expects 400), the self-delete rule, and a shared current-user lookup. |

---

## 6. Verification

```bash
docker compose up -d     # not needed for the unit tests, only for the container tests
./mvnw test              # 53 tests, 0 failures
./mvnw test -Dtest='*ServiceTest'   # just the 27 unit tests, no Docker needed
```

---

## 7. Next: Phase 5 (controllers & DTOs)

1. `ProjectController`, `TaskController`, `UserController` calling these services, with `@Valid` on request bodies.
2. Response DTOs (`ProjectResponse`, `TaskResponse`, `UserResponse`, `PaginatedResponse<T>`) and MapStruct mappers. Services return entities, so mapping happens in the controller.
3. **Lazy loading:** `Task.project` and `Task.assignee` are `LAZY`, and `open-in-view` is off. Reading `task.getAssignee().getEmail()` *after* the service's transaction has ended throws `LazyInitializationException`. Reading only the ids is safe. Keep this in mind when designing `TaskResponse`.
4. **Gap to decide on:** registration only creates ADMINs, and there's no endpoint to add a `MANAGER` or `USER` to an organization, so the other roles can't be created through the API yet.
