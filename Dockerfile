# --- Build stage ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Cache dependencies separately from source so code changes don't re-download everything
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

# --- Runtime stage ---
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN apk add --no-cache ffmpeg

# Adjust the jar name/pattern if your artifactId or version differs
COPY --from=build /build/target/*.jar app.jar

EXPOSE 8443
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
