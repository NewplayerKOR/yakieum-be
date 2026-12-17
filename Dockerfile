# =============================================================================
# 1단계(builder): JDK 25 환경에서 실행 가능한 Spring Boot JAR를 빌드한다.
# 멀티스테이지 빌드를 사용해 최종 런타임 이미지에 JDK와 소스 코드를 남기지 않는다.
# =============================================================================
FROM eclipse-temurin:25-jdk-noble AS builder

WORKDIR /workspace

# 소스 코드보다 변경 빈도가 낮은 Gradle Wrapper·빌드 설정을 먼저 복사해 의존성 레이어를 캐싱한다.
COPY gradlew gradlew.bat settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY config ./config
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon

# 애플리케이션 소스를 복사한 뒤 사전 검증된 코드로 실행 JAR(bootJar)만 빠르게 패키징한다.
COPY src ./src
RUN ./gradlew bootJar -x test --no-daemon \
    && cp build/libs/*-SNAPSHOT.jar /workspace/app.jar

# =============================================================================
# 2단계(runtime): 최소 JRE 25 비루트(non-root) 런타임 이미지를 구성한다.
# 보안 격리, 컨테이너 메모리 비율 기반 힙 제어, SIGTERM Graceful Shutdown, HEALTHCHECK를 적용한다.
# =============================================================================
FROM eclipse-temurin:25-jre-noble AS runtime

# 헬스체크(curl)와 서울 타임존(tzdata)만 최소 설치하고, 권한 상승 위험을 줄이기 위해 로그인 셸이 없는 비루트 시스템 계정(app)을 생성한다.
RUN DEBIAN_FRONTEND=noninteractive apt-get update \
    && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends curl tzdata \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app \
    && useradd --system --gid app --home-dir /app --shell /usr/sbin/nologin app

WORKDIR /app

# 빌드 단계 산출물 JAR의 소유권을 app 계정으로 제한해 복사한다.
COPY --from=builder --chown=app:app /workspace/app.jar /app/app.jar

# 컨테이너 메모리 한도의 75%(초기 50%)를 힙으로 동적 할당해 OOM Killer 개입을 완화하고, OOM 발생 시 좀비 상태를 막기 위해 즉시 종료한다.
ENV TZ=Asia/Seoul \
    SERVER_PORT=8080 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:InitialRAMPercentage=50.0 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

EXPOSE 8080

# 이후 모든 런타임 프로세스를 비루트 app 사용자 권한으로 실행한다.
USER app

# 컨테이너 종료 시 SIGTERM을 전달해 Spring Boot Graceful Shutdown이 정상 동작하도록 보장한다.
STOPSIGNAL SIGTERM

# 오케스트레이터가 앱 기동 완료 및 생존 여부를 /api/health 응답으로 주기적 확인한다.
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD sh -c 'curl -fsS "http://127.0.0.1:${PORT:-${SERVER_PORT:-8080}}/api/health" || exit 1'

# exec로 JVM을 PID 1 프로세스로 치환해 셸이 SIGTERM 시그널을 가로채지 않도록 한다.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
