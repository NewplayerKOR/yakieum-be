# =============================================================================
# Stage 1: Build executable Spring Boot JAR with JDK 25
# =============================================================================
FROM eclipse-temurin:25-jdk-noble AS builder

WORKDIR /workspace

# Cache Gradle wrapper and build metadata first
COPY gradlew gradlew.bat settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY config ./config
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon

# Copy application source and build executable bootJar
COPY src ./src
RUN ./gradlew bootJar -x test --no-daemon \
    && cp build/libs/*-SNAPSHOT.jar /workspace/app.jar

# =============================================================================
# Stage 2: Minimal JRE 25 non-root runtime image with HEALTHCHECK & Graceful Shutdown
# =============================================================================
FROM eclipse-temurin:25-jre-noble AS runtime

RUN DEBIAN_FRONTEND=noninteractive apt-get update \
    && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends curl tzdata \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app \
    && useradd --system --gid app --home-dir /app --shell /usr/sbin/nologin app

WORKDIR /app

COPY --from=builder --chown=app:app /workspace/app.jar /app/app.jar

ENV TZ=Asia/Seoul \
    SERVER_PORT=8080 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:InitialRAMPercentage=50.0 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

EXPOSE 8080

USER app

STOPSIGNAL SIGTERM

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD sh -c 'curl -fsS "http://127.0.0.1:${PORT:-${SERVER_PORT:-8080}}/api/health" || exit 1'

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
