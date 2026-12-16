# syntax=docker/dockerfile:1

# ---------- Stage 1: build (JDK + Maven) ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
# The tests run during the build
ARG SKIP_TESTS=false
# The cache mount keeps ~/.m2 between builds: dependencies are not downloaded again.
# The result is one self-contained jar (maven-shade-plugin): target/rentaltracker.jar
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q package -DskipTests="${SKIP_TESTS}"

# ---------- Stage 2: run (JRE only) ----------
FROM eclipse-temurin:21-jre
# Not root. /data belongs to this user; it is created BEFORE the VOLUME instruction,
RUN useradd --system --uid 10001 --user-group --no-create-home app \
 && mkdir /data \
 && chown app /data
WORKDIR /app
COPY --from=build /build/target/rentaltracker.jar app.jar

# The database (rental-tracker.db) and the log (app.log) are written to /data.
VOLUME /data

USER app

ENTRYPOINT ["java", "-XX:+UseSerialGC", "-Xmx256m", "-jar", "/app/app.jar", "/data/rental-tracker.db"]
