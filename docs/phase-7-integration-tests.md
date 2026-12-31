# Phase 7 — Integration Tests with Testcontainers

**Goal:** A full integration test suite that runs against a real PostgreSQL container and proves the auth flow, tenant isolation and role rules.

> Unfamiliar annotation or class? See [`glossary.md`](glossary.md).

**Result:** Most of the plan's list was already covered by the tests written in Phases 3–6, so this phase was a **gap analysis**: compare each plan item with the existing tests, then fill the gaps. Three new test classes (9 tests) cover what was missing: the whole sign-up journey on real endpoints, writes across tenants, and role rules with real accounts. The Mockito "self-attaching" warning is fixed in `pom.xml`. `./mvnw verify` passes **99 tests** (90 from earlier phases + 9 new) against a real Postgres.

---

## 1. Files added or changed

| File | Purpose |
|---|---|
| `test/.../security/AuthFlowIntegrationTest.java` | New: register → login → protected endpoint → refresh → new token, in one test. |
| `test/.../TenantIsolationIntegrationTest.java` | New: organization B tries to change or detect organization A's data. |
| `test/.../security/RoleAccessIntegrationTest.java` | New: USER / MANAGER / ADMIN rules with real, logged-in accounts. |
| `test/.../AbstractIntegrationTest.java` | Gained `createTask`, `createUser`, `createUserJson` (moved from the Task and User test classes, now shared). |
| `test/.../controller/TaskControllerIntegrationTest.java`, `UserControllerIntegrationTest.java` | Their private copies of those helpers removed. |
| `pom.xml` | `maven-dependency-plugin` + Surefire `argLine`: Mockito loaded as a Java agent (§5). |

No production code changed.

---

## 2. Gap analysis: plan vs. existing tests

| Plan item | Before this phase | Gap filled by |
|---|---|---|
| Base class with a real Postgres | `AbstractIntegrationTest` + `TestcontainersConfiguration` (P1/P5) | Nothing to add; built differently than the plan (§6). |
| Auth flow: register → login → JWT → protected endpoint | Each step tested separately, against a test-only `/api/test/tenant` endpoint | `AuthFlowIntegrationTest` |
| Project CRUD, paginated, org-scoped | `ProjectControllerIntegrationTest` | — |
| Task CRUD | `TaskControllerIntegrationTest` | — |
| Cross-tenant isolation | Reads covered; also project update/delete | `TenantIsolationIntegrationTest`: task **update/delete** and user **delete** across tenants |
| RBAC: USER can't delete (403), ADMIN can | Tested with made-up tokens for users and projects that don't exist in the database | `RoleAccessIntegrationTest` |
| Cross-tenant task assignment → 400 | On **create** only (the update case only as a service unit test) | `TenantIsolationIntegrationTest`: on **update**, over HTTP |
| `./mvnw verify` green | Green, with the Mockito warning | §5 |

---

## 3. The new tests

### 3.1 `AuthFlowIntegrationTest`

| Test | Shows |
|---|---|
| `registerThenLoginThenUseAndRefreshTheToken` | Each step uses only what the previous response returned. The last step proves the refreshed token is for the **same organization**: it sees the project created with the first token. |
| `withoutATokenTheSameEndpointIs401WithTheErrorEnvelope` | The same real endpoint without a token: 401 with our JSON body. |

### 3.2 `TenantIsolationIntegrationTest`

The rule in every test: **check the response, then check A's data as A.** A 404 status alone doesn't prove nothing was written.

| Test | Shows |
|---|---|
| `otherOrganizationCannotUpdateOrDeleteATask` | B's `PUT` and `DELETE` on A's task are 404; A's task still has its title and status. |
| `otherOrganizationCannotDeleteAUser` | B's admin deleting A's member is 404; the member can still log in. |
| `anotherOrganizationsIdLooksExactlyLikeAnIdThatDoesNotExist` | Same status and message pattern for "exists in another org" and "doesn't exist". Otherwise B could probe ids to learn which exist elsewhere (the Phase 4 decision to answer 404, not 403). |
| `reassigningATaskToAnotherOrganizationsUserIs400AndChangesNothing` | 400 with "Assignee [...] is not a user of your organization", and **none** of the update is applied, not even the valid title and status: `TaskService.update` checks the assignee before changing any field. |

### 3.3 `RoleAccessIntegrationTest`

Members are created by the admin through `POST /api/users` and log in with a password, like real accounts.

| Test | Shows |
|---|---|
| `userCanCreateAndEditButNotDelete` | USER may create projects and tasks and update tasks; both `DELETE`s are 403 "Access denied" (the body from `SecurityErrorHandler`), and both resources still exist. |
| `managerCanDeleteTasksAndProjects` | MANAGER passes the delete rule and the delete really happens (204). |
| `adminDeletingAProjectAlsoRemovesItsTasks` | ADMIN delete is 204, and the project's task is gone too (`ON DELETE CASCADE` in the schema). |

---

## 4. Shared helpers in the base class

`createTask` and `createUser` were private methods in two test classes; the new classes need them too. They're now `protected` methods in `AbstractIntegrationTest`, which every subclass can call. Helpers available to all integration tests:

| Helper | Does |
|---|---|
| `registerNewOrganization()` | New organization; returns its ADMIN as a `LoggedInUser` (token, id, organizationId). |
| `login(email, password)` | Logs in over the API. |
| `createProject(user, name)` / `createTask(user, projectId, title, assigneeId)` / `createUser(admin, email, role)` | Create over the API, return the new id. |
| `as(user, request[, json])` | Adds the Bearer header (and a JSON body). |
| `uniqueEmail()` | The database is shared by all tests, so each test makes its own users and organizations. |

---

## 5. The Mockito agent (`pom.xml`)

To mock classes, Mockito needs a **Java agent**, which may rewrite classes as the JVM loads them. Until now it **attached itself** to the running test JVM. Recent JDKs warn about that and will block it by default in the future, which would break every Mockito test.

The fix is to start the test JVM with `-javaagent:<mockito-core jar>`:

```xml
<!-- 1. creates the property ${org.mockito:mockito-core:jar} = path of the jar in ~/.m2 -->
<artifactId>maven-dependency-plugin</artifactId>   goal: properties   (runs in the first phase, initialize)

<!-- 2. Surefire runs the tests in a forked JVM; argLine = extra options for that JVM -->
<artifactId>maven-surefire-plugin</artifactId>
<argLine>-javaagent:${org.mockito:mockito-core:jar}</argLine>
```

The path comes from the dependency plugin, not typed in by hand, because it differs per machine and changes when Spring Boot upgrades Mockito. Neither plugin needs a `<version>`: the Spring Boot parent pins them. This only affects test runs; the app itself never loads Mockito.

The remaining JVM line *"Sharing is only supported for boot loader classes..."* was there before this change too. It's informational (part of a startup cache is disabled) and doesn't affect results. `-Xshare:off` in `argLine` would hide it.

---

## 6. Where we changed the plan

| Plan | What we have | Why |
|---|---|---|
| `@SpringBootTest(webEnvironment = RANDOM_PORT)` + `TestRestTemplate` | `@SpringBootTest` + `MockMvc` | The plan allows either. MockMvc runs the same security filters and controllers without a network, is faster, and its `jsonPath` checks are already used everywhere. Its one blind spot (no forward to `/error`) doesn't matter: our handlers write every error body themselves (Phase 6). |
| `@Testcontainers` + `@Container` static field + `@DynamicPropertySource` | A `PostgreSQLContainer` **bean** with `@ServiceConnection` in `TestcontainersConfiguration` | Same result in less code: Spring Boot starts the container with the context and passes its URL and credentials to the datasource itself. Because the container belongs to the context, test classes sharing a context also share one container. |
| "returns 403 or 404" for cross-tenant access | Always 404, and the tests require it | §3.2; decided in Phase 4. |

---

## 7. How many containers a run starts

A run starts **4** Postgres containers, one per distinct Spring test context (see "context caching" in the glossary):

| Context | Used by |
|---|---|
| `AbstractIntegrationTest` | all classes extending it (8) |
| `AuthSecurityIntegrationTest` | its nested `@TestConfiguration` (the test-only `/api/test/tenant` endpoint) makes its context different |
| `TenantIsolationRepositoryTest` | `@DataJpaTest`: only the JPA layer |
| `TaskApiApplicationTests` | plain `@SpringBootTest` without MockMvc |

Each costs about 1 s to start. That's acceptable, so it was left as is.

---

## 8. Known gaps (for later)

1. Still open from Phase 6 §8: errors that never reach Spring MVC/Security go through Boot's `/error` page; unknown JSON fields are silently ignored.
2. Still open from Phase 5: no "change my password" endpoint for admin-created users.
3. The duplicate-email **race** is only unit-tested (Phase 6 §5); a real concurrent test would be unreliable.

---

## 9. Verification

```bash
./mvnw verify                                          # 99 tests, 0 failures; Docker must be running
./mvnw test -Dtest='AuthFlowIntegrationTest,TenantIsolationIntegrationTest,RoleAccessIntegrationTest'
                                                       # just this phase's tests
```

The output no longer contains "Mockito is currently self-attaching".

---

## 10. Next: Phase 8 (polish & documentation)

From `implementation_plan.md` Phase 8, with what's already known:

1. **README**: architecture, running locally, running tests, API table.
2. **Swagger annotations**: `@Tag`/`@Operation`/`@ApiResponse` on controllers. `OpenApiConfig`, the Bearer scheme and `@ParameterObject` already exist (Phase 5); `OpenApiDocsIntegrationTest` can check additions.
3. **Dockerfile**: the plan says `maven:3.9-eclipse-temurin-17` / `eclipse-temurin:17-jre-alpine`, but the project is on **Java 25** (`pom.xml`), so the images must be Java 25.
4. **docker-compose**: add the app service next to Postgres (prod profile, `JWT_SECRET` from the environment).
5. **Final review**: no `org_id` from request bodies in any service; `TenantContext` always cleared in `finally` (already tested: `accessTokenSetsTenantContextForRequestAndItIsClearedAfterwards`).
