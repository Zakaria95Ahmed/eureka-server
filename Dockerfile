# Stage 1: Build (relies on installed mvn in base image; no mvnw)
FROM maven:3.9.12-amazoncorretto-21 AS build
WORKDIR /app

# Cache dependencies
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Compile the service into an executable jar
COPY src ./src
RUN mvn clean package -DskipTests -B

# Stage 2: Runtime (non-root app user)
FROM amazoncorretto:21-alpine
WORKDIR /app

RUN addgroup -S app && adduser -S app -G app

COPY --from=build --chown=app:app /app/target/*.jar app.jar

USER app

EXPOSE 8761 8094

# Container health for Docker/compose: readiness on the management port (needs BusyBox wget in the runtime image).
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 CMD wget -q -O /dev/null http://127.0.0.1:${MANAGEMENT_PORT:-8094}/actuator/health/readiness || exit 1

ENTRYPOINT ["java","-XX:MaxRAMPercentage=75.0","-XX:+ExitOnOutOfMemoryError","-Duser.timezone=UTC","-jar","app.jar"]