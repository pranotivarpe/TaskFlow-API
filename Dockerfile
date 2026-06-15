# ── Stage 1: Build ──────────────────────────────────────────────────────────
# Use the official Maven + JDK 21 image to compile the project
FROM maven:3.9.6-eclipse-temurin-21 AS build
WORKDIR /app

# Copy pom.xml first — Docker layer caching means dependencies are only
# re-downloaded when pom.xml changes, not on every code change
COPY pom.xml .
RUN mvn dependency:go-offline -q

# Copy source code and build the JAR, skipping tests (tests run in CI, not here)
COPY src ./src
RUN mvn package -DskipTests -q

# ── Stage 2: Run ─────────────────────────────────────────────────────────────
# Use a slim JRE-only image — no compiler needed at runtime, smaller final image
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
