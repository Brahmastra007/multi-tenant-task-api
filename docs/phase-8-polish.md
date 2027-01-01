# Phase 8 — Polish & Documentation

**Goal:** The project is presentable, runnable from a README, and containerized.

> Unfamiliar annotation or class? See [`glossary.md`](glossary.md).

**Result:** A multi-stage `Dockerfile` (Java 25) and an `app` service in `docker-compose.yml`, so `docker compose up --build` starts the whole stack. Every endpoint is documented in Swagger UI with a tag, a summary and its real error responses, all shown with the `ErrorResponse` body. A `README.md` explains the architecture, running, testing and the API. The final review found no way for a client to choose the organization. `./mvnw verify` passes **100 tests** (99 + 1 new).

---

## 1. Files added or changed

| File | Purpose |
|---|---|
| `Dockerfile` | New: build the jar with the JDK, run it on a JRE-only image as a non-root user (§2). |
| `.dockerignore` | New: keeps `target/`, `.git/`, `.env`, editor folders and docs out of the build. |
| `docker-compose.yml` | New `app` service next to `postgres` (§3). |
| `.gitignore` | `.env` added: it holds `JWT_SECRET`. |
| `config/OpenApiConfig.java` | New `OpenApiCustomizer` bean: every 4xx/5xx response gets the `ErrorResponse` body (§4.2). |
| `controller/*Controller.java` (4) | `@Tag`, `@Operation`, `@ApiResponse` (§4.1). Two Javadoc comments moved into `@Operation` descriptions. |
| `application.yaml` | `springdoc.default-produces-media-type: application/json` (§4.3). |
| `test/.../config/OpenApiDocsIntegrationTest.java` | New test: tags, summaries, error responses (§4.4). |
| `README.md` | New (§5). |

---

## 2. The Dockerfile

Two stages. Only the last one becomes the image.

| Step | Why |
|---|---|
| `FROM eclipse-temurin:25-jdk-alpine AS build` | Full JDK to compile. Alpine = small Linux. |
| `COPY mvnw pom.xml` + `.mvn`, then `RUN ./mvnw dependency:go-offline` | Dependencies download in their **own layer**, which only reruns when `pom.xml` changes. Locally `~/.m2` keeps them between builds; in a Docker build this cached layer plays that role. |
| `COPY src`, then `RUN ./mvnw package -DskipTests` | Builds the fat jar. Tests need Docker (Testcontainers), which a build doesn't have: run `./mvnw verify` first. |
| `FROM eclipse-temurin:25-jre-alpine` | Fresh stage with only the Java runtime: no JDK, Maven, source or `~/.m2`. |
| `adduser` + `USER app` | Don't run as root. |
| `COPY --from=build .../task-api-*.jar app.jar` | Take only the jar from stage 1. |
| `ENTRYPOINT ["java", "-jar", "app.jar"]` | JSON form: Java is the main process and receives the stop signal, so Spring shuts down cleanly. |

No configuration is in the image: profile, database and `JWT_SECRET` come from environment variables at start. The image is about 434 MB.

---

## 3. The compose `app` service

- `build: .` builds from the Dockerfile; `docker compose up --build` rebuilds after code changes.
- `depends_on: postgres: condition: service_healthy` waits for the existing `pg_isready` healthcheck, so Flyway doesn't start before the database.
- `SPRING_PROFILES_ACTIVE: prod` selects `application-prod.yaml`.
- `DB_URL` uses host **`postgres`**, the service name. Inside a container `localhost` is the container itself.
- `JWT_SECRET: ${JWT_SECRET:-}` comes from the shell or a git-ignored `.env` file. If it's unset the value is empty and the app refuses to start (`@NotBlank` on `JwtProperties.secret`). The "required" syntax `${JWT_SECRET:?}` wasn't used because compose checks it for the whole file, which would also break `docker compose up -d postgres`.

Dev is unchanged: `docker compose up -d postgres` + `./mvnw spring-boot:run`.

---

## 4. Swagger annotations

### 4.1 On the controllers

- `@Tag(name, description)` on each controller groups its endpoints in Swagger UI ("Projects" instead of `project-controller`).
- `@Operation(summary, description)` on each method. API-relevant Javadoc ("also deletes its tasks") moved into `description`, where API users see it.
- `@ApiResponse(responseCode, description)` for each error an endpoint really returns. Responses shared by the whole controller go **on the class** and springdoc copies them to every method: 401 on Projects, Tasks and Users, plus 403 on Users (ADMIN only). Auth is public, so it has no class-level 401.

### 4.2 One place for the error body: `OpenApiCustomizer`

springdoc calls every `OpenApiCustomizer` bean with the finished document. Ours:
1. adds the `ErrorResponse` and `FieldError` schemas (`ModelConverters.readAll`). springdoc wouldn't add them itself, because no controller method returns `ErrorResponse`;
2. sets a `$ref` to `ErrorResponse` as the body of every 4xx/5xx response.

So each annotation stays one line, with no `content = @Content(schema = @Schema(implementation = ErrorResponse.class))` repeated about 30 times. It also prevents a wrong body: for an `@ApiResponse` without content, springdoc shows the method's **return type**, which would claim a 404 returns a `ProjectResponse`.

### 4.3 Two springdoc pitfalls

| Symptom | Cause | Fix |
|---|---|---|
| GET/PUT lost their `200` response | Once a method declares any `@ApiResponse`, springdoc stops generating the default one. 201/204 survived because `@ResponseStatus` names them. | `@ApiResponse(responseCode = "200", ...)` on those methods. springdoc still fills the body from the return type. |
| Success bodies listed as `*/*` | The controllers don't declare `produces`. | `springdoc.default-produces-media-type: application/json`. |

### 4.4 Test

`OpenApiDocsIntegrationTest.controllersDocumentTagsSummariesAndErrorResponses` checks a tag and summary, that `GET /api/projects/{id}` keeps its `200` with `ProjectResponse`, that its 404 and class-level 401 point to `ErrorResponse`, that Users' class-level 403 reaches `DELETE`, and that `register` has no 401.

---

## 5. README

Architecture as a Mermaid diagram (GitHub draws it), the layers, how tenant isolation works, a small entity diagram, running (dev and Docker), tests, an API table, the error format and links to these docs. The curl examples and the error sample were checked against the running app.

---

## 6. Final review

| Check | Result |
|---|---|
| No `org_id` from a request body | Passed. No request DTO has an organization field (`RegisterRequest` has only a *name*, for the new organization). Services read it only from `TenantContext.get()`; `refresh` takes it from the signed token. Tenant repositories have no unscoped finders at all (`TenantScopedRepository`). |
| `TenantContext` always cleared | Passed. `JwtAuthenticationFilter` clears it in `finally`, tested by `accessTokenSetsTenantContextForRequestAndItIsClearedAfterwards` (Phase 3). |

---

## 7. Where we changed the plan

| Plan | What we have | Why |
|---|---|---|
| `maven:3.9-eclipse-temurin-17` / `eclipse-temurin:17-jre-alpine` | `eclipse-temurin:25-jdk-alpine` + `./mvnw` / `eclipse-temurin:25-jre-alpine` | The project is on Java 25. The wrapper pins the same Maven (3.9.16) as local builds. |
| `@ApiResponse` with a body on each endpoint | One-line `@ApiResponse` + `OpenApiCustomizer` for the body | §4.2. |

---

## 8. Known gaps (for later)

1. Still open from Phases 5–6: `/error` fallback for errors outside Spring MVC/Security, unknown JSON fields silently ignored, no "change my password" endpoint.
2. No request logging. It was offered (a small `OncePerRequestFilter` logging method, path, status and duration) and declined for now.
3. The image (434 MB) could be smaller, e.g. with Spring Boot's layered jar or a custom `jlink` runtime. The app container has no healthcheck (that would need Spring Boot Actuator).
4. Not documented: the 400 for a non-UUID id in the path.
5. No CI: `./mvnw verify` and the Docker build only run by hand.

---

## 9. Verification

```bash
./mvnw verify                                  # 100 tests, 0 failures; Docker must be running

echo "JWT_SECRET=$(openssl rand -base64 32)" > .env
docker compose up --build                      # prod profile, Flyway migrates, app on :8080
curl -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"organizationName":"Acme","email":"admin@acme.com","password":"password123"}'   # 201
docker compose down
```

Checked in this phase: register returns 201 and a request without a token 401 in Docker; the process runs as `app`; without `JWT_SECRET` the app exits with `app.jwt.secret: must not be blank`. Swagger UI lists all 16 endpoints, each with its success and error responses.

---

## 10. Next

The `implementation_plan.md` phases are complete. Possible next steps: the gaps in §8, CI (GitHub Actions running `./mvnw verify` and the Docker build), or features such as task filtering by status or assignee.
