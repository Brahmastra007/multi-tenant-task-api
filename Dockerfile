# Multi-stage build: compile with the full JDK, run on a small JRE-only image.
# Build:  docker build -t task-api .      (or: docker compose up --build)

# ---- Stage 1: build the jar ----
FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /workspace

# Maven wrapper + pom first: this layer (and the downloaded dependencies) is cached
# until pom.xml changes, so code-only changes rebuild quickly.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN ./mvnw --batch-mode dependency:go-offline

COPY src src
# Tests need Docker (Testcontainers), which isn't available inside a build; run ./mvnw verify beforehand.
RUN ./mvnw --batch-mode package -DskipTests

# ---- Stage 2: runtime image ----
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

# Don't run as root: a compromised app then can't modify the container's system files.
RUN addgroup -S app && adduser -S app -G app
USER app

COPY --from=build /workspace/target/task-api-*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
