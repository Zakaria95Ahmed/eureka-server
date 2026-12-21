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

ENTRYPOINT ["java", "-Duser.timezone=UTC", "-jar", "app.jar"]