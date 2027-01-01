# Multi-Tenant Task API

A REST backend for project and task management in which many organizations (**tenants**) share one database, and none can see or change another's data. Stateless JWT authentication and role-based access (`ADMIN`, `MANAGER`, `USER`). Integration tests run against a real PostgreSQL.

**Stack:** Java 25 · Spring Boot 4.1 (Web MVC, Data JPA, Security, Validation) · PostgreSQL 18 · Flyway · jjwt · MapStruct · Lombok · springdoc-openapi · JUnit 5, Mockito, Testcontainers · Docker

---

## Architecture

```mermaid
flowchart TD
    client["Client (curl, Postman, Swagger UI)"]
    subgraph app["Spring Boot app"]
        filter["JwtAuthenticationFilter<br/>validates the token, sets TenantContext"]
        rules["SecurityConfig rules<br/>401 / 403 via SecurityErrorHandler"]
        controller["Controllers<br/>HTTP + @Valid, DTOs via MapStruct"]
        service["Services<br/>business rules, org id from TenantContext"]
        repo["Spring Data repositories<br/>every query filtered by org_id"]
        advice["GlobalExceptionHandler<br/>exceptions → ErrorResponse JSON"]
    end
    db[("PostgreSQL<br/>schema by Flyway")]

    client -->|"Authorization: Bearer &lt;JWT&gt;"| filter --> rules --> controller --> service --> repo --> db
    controller -. exceptions .-> advice
```

| Layer | Package | Responsibility |
|---|---|---|
| Security | `security`, `config` | Parse the JWT, put the user's organization in `TenantContext` (cleared after every request), apply role rules |
| Web | `controller`, `dto`, `mapper` | Map URLs to methods, validate request bodies, convert entities to response DTOs |
| Business | `service` | Tenant checks, cross-entity rules (an assignee must belong to your organization) |
| Persistence | `repository`, `domain` | JPA entities and queries; every lookup takes an organization id |
| Errors | `exception` | One JSON error format for every failure |

### How tenant isolation works

- **Shared schema, discriminator column:** `users`, `projects` and `tasks` each have an `org_id`.
- **The org id never comes from the client.** It is read from the signed JWT into `TenantContext`; no request body has an organization field.
- **Every query is scoped:** tenant repositories extend `TenantScopedRepository`, which has only finders like `findByIdAndOrganizationId`; an unscoped `findById` doesn't exist, so it can't be called by mistake. Another tenant's data is answered with **404**, so its existence isn't revealed.
- **The database enforces it too:** composite foreign keys `(project_id, org_id)` and `(assignee_id, org_id)` make a task pointing at another organization's project or user impossible.

```mermaid
erDiagram
    organizations ||--o{ users : has
    organizations ||--o{ projects : has
    projects ||--o{ tasks : contains
    users |o--o{ tasks : "assigned to"
```

---

## Running locally

**Prerequisites:** Java 25 and Docker. Maven comes with the project (`./mvnw`).

### Development (app on your machine)

```bash
docker compose up -d postgres      # PostgreSQL on localhost:5432
./mvnw spring-boot:run             # app on http://localhost:8080 (dev profile)
```

The `dev` profile logs SQL and uses a built-in JWT key. Flyway creates the tables on first start.

### Whole stack in Docker

```bash
echo "JWT_SECRET=$(openssl rand -base64 32)" > .env   # once; .env is git-ignored
docker compose up --build
```

This builds the image from the `Dockerfile` (multi-stage: JDK to build, JRE to run, non-root user) and runs it with the `prod` profile, which has no default key: without `JWT_SECRET` the app refuses to start.

Stop with `docker compose down` (data is kept in a volume; `down -v` deletes it).

### Try it

Open **Swagger UI** at <http://localhost:8080/swagger-ui.html>, or use curl:

```bash
# Register: creates an organization with you as ADMIN and returns tokens
curl -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"organizationName":"Acme","email":"admin@acme.com","password":"password123"}'

TOKEN=<accessToken from the response>

curl -X POST localhost:8080/api/projects -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"name":"Website redesign"}'
curl localhost:8080/api/projects -H "Authorization: Bearer $TOKEN"
```

To look at the data: `docker exec -it taskapi-postgres psql -U taskapi -d taskapi`.

---

## Running the tests

```bash
./mvnw verify
```

Docker must be running: integration tests start a throwaway PostgreSQL with **Testcontainers**. The suite covers the auth flow, tenant isolation (reads and writes across organizations), role rules, validation and error responses, plus unit tests for services and the exception handler.

---

## API

Access tokens last 15 minutes, refresh tokens 7 days. Send the access token as `Authorization: Bearer <token>`. List endpoints are paginated: `?page=0&size=20&sort=createdAt,desc` (max size 100).

| Method | Path | Who | Description |
|---|---|---|---|
| POST | `/api/auth/register` | public | Create an organization and its first ADMIN; returns tokens |
| POST | `/api/auth/login` | public | Email + password → tokens |
| POST | `/api/auth/refresh` | public | Refresh token → new tokens |
| GET | `/api/projects` | any role | List projects |
| POST | `/api/projects` | any role | Create a project |
| GET | `/api/projects/{id}` | any role | Get a project |
| PUT | `/api/projects/{id}` | any role | Replace a project |
| DELETE | `/api/projects/{id}` | ADMIN, MANAGER | Delete a project and its tasks |
| GET | `/api/projects/{projectId}/tasks` | any role | List a project's tasks |
| POST | `/api/projects/{projectId}/tasks` | any role | Create a task (starts as `TODO`) |
| GET | `/api/tasks/{id}` | any role | Get a task |
| PUT | `/api/tasks/{id}` | any role | Replace a task (status `TODO`, `IN_PROGRESS`, `DONE`; assignee) |
| DELETE | `/api/tasks/{id}` | ADMIN, MANAGER | Delete a task |
| GET | `/api/users` | ADMIN | List the organization's users |
| POST | `/api/users` | ADMIN | Add a user with any role |
| DELETE | `/api/users/{id}` | ADMIN | Remove a user (their tasks become unassigned) |

Every error has the same shape:

```json
{
  "timestamp": "2027-01-01T12:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/projects",
  "fieldErrors": [{ "field": "name", "message": "must not be blank" }]
}
```

The full, interactive reference is Swagger UI; the raw OpenAPI JSON is at `/v3/api-docs`.

---

## Documentation

How and why each part was built, phase by phase, in [`docs/`](docs/):

1. [Project bootstrap](docs/phase-1-project-bootstrap.md)
2. [Domain model](docs/phase-2-domain-model.md)
3. [Security & multi-tenancy](docs/phase-3-security.md)
4. [Service layer](docs/phase-4-service-layer.md)
5. [Controllers & DTOs](docs/phase-5-controllers.md)
6. [Exception handling](docs/phase-6-exception-handling.md)
7. [Integration tests](docs/phase-7-integration-tests.md)
8. [Polish & Docker](docs/phase-8-polish.md)

Every annotation and library used is explained in the [glossary](docs/glossary.md).
