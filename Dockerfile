# syntax=docker/dockerfile:1
# Production image for the OPES Java backend (Java 21, Spring Boot). Multi-stage, non-root, NO secrets baked in:
# every secret and connection string is supplied at run time through environment variables (docs/GO_LIVE_RUNBOOK.md section 4).
# Build:  docker build -t opes-api:local .
# Run:    docker run --rm -p 8080:8080 --env-file <your untracked env file> opes-api:local   (profile "prod" fails closed without the required variables)

# ---- build stage ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
# resolve dependencies first so this layer is cached until pom.xml changes
COPY pom.xml ./
RUN mvn -B -q -Dmaven.artifact.threads=1 dependency:go-offline
COPY src ./src
COPY docs/events ./docs/events
# tests run in CI (mvn verify); the image build only packages
RUN mvn -B -q -Dmaven.artifact.threads=1 -DskipTests package \
    && cp target/mobileclinic-platform-*.jar /build/app.jar

# ---- runtime stage ----
FROM eclipse-temurin:21-jre-alpine AS runtime
RUN addgroup -S -g 10001 opes && adduser -S -u 10001 -G opes -H -s /sbin/nologin opes
WORKDIR /app
COPY --from=build --chown=10001:10001 /build/app.jar /app/app.jar
# production overlay: only active with SPRING_PROFILES_ACTIVE=prod; contains no secrets (placeholders resolve from the environment)
COPY --chown=10001:10001 config/application-prod.yml /app/config/application-prod.yml

ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"
USER 10001:10001
EXPOSE 8080
# liveness only (no details, no credentials): see docs/HEALTHCHECK.md
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -q -O /dev/null "http://127.0.0.1:${JAVA_PORT}/actuator/health/liveness" || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
