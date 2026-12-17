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
# Not root. /data (the database) and /logs (the log file) belong to this user. They are created BEFORE
# the VOLUME instruction, so a volume attached there inherits the owner and the application can write to it.
RUN useradd --system --uid 10001 --user-group --no-create-home app \
    && mkdir -p /data /logs \
    && chown app:app /data /logs
WORKDIR /app
COPY --from=build /build/target/rentaltracker.jar app.jar

# Where the application writes (read by Main). docker-compose.yaml sets the same variables explicitly;
# the defaults here make a plain "docker run -it rental-tracker" work too.
ENV DB_PATH=/data/rental-tracker.db \
    LOG_PATH=/logs/app.log

# Both directories are volumes: nothing is ever stored in the container's own layer.
# To keep the data between containers attach named volumes (compose.yaml does it).
VOLUME ["/data", "/logs"]

USER app

ENTRYPOINT ["java", "-XX:+UseSerialGC", "-Xmx256m", "-jar", "/app/app.jar"]
