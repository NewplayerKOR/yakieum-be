# TASKS_PHASE_22.md - Phase 22 완료 작업 원문 보관

- **대상 Phase**: Phase 22 (운영 Neon PostgreSQL 80.2 CU-hours 과다 소진 원인 실측 규명, Secret Manager 긴급 복구 및 `prod` 프로파일 서버리스 절전 Fail-Safe 하드닝)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P22-QA-01` 운영 Neon PostgreSQL 80.2 CU-hours 과다 소진 원인 실측 규명, Secret Manager 긴급 복구(`SCHEDULING_ENABLED=false`) 및 `prod` 프로파일 서버리스 절전 Fail-Safe 하드닝
  - **Phase**: Phase 22
  - **담당**: QA / DevOps
  - **우선순위**: P0
  - **완료일**: 2026-12-13
  - **대상 브랜치 / 리비전**: `main` (`5f3ba06`, Cloud Run 리비전 `yakieum-back-00019-q2h`)
  - **목표**:
    1. Neon PostgreSQL 월간 무료 컴퓨트(`100 CU-hours`) 중 `80.2 CU-hours`(80%)가 13.4일 만에 소진된 원인을 운영 GCP(`phill-log-prod`) 실측으로 규명한다.
    2. 운영 Secret Manager(`phill-log-secrets-key`)와 로컬 `.env.prod`를 즉시 복구하고, 저장소 `application.yaml` `prod` 프로파일에 서버리스 절전 Fail-Safe 기본값·회귀 테스트·배포 가이드를 반영해 재발을 원천 차단한다.
    3. 전체 Gradle 회귀 검증 통과 및 `origin/main` 자동 배포(`deploy-cloudrun.yml`) 후 실운영 새 리비전에서 내장 `@Scheduled` 0건 및 Smart Gate 정상 동작을 검증한다.
  - **완료 기준 (DoD)**:
    - 운영 Secret Manager `SCHEDULING_ENABLED=false`, `DB_POOL_IDLE_TIMEOUT_MS=30000` 반영 및 로컬 `.env.prod` 동기화(비밀값 무노출).
    - 전체 Gradle 회귀(`checkstyleMain`, `checkstyleTest`, `test`, `check`, `jacocoTestReport`, `bootJar`) 100% 통과(Checkstyle 0건, JaCoCo 회귀 없음).
    - 운영 Cloud Run 새 리비전 배포 후 `/api/health` 200, `/tick` 200, `[scheduling-*]` 내장 스케줄러 실행 `0건` 실증.
  - **실제 결과**:
    - **운영 GCP(`phill-log-prod`) 포렌식 실측 진단 (2026-12-13)**:
      - Cloud Scheduler `/tick` 24시간 1,458건 전부 `200 OK`(`p50=76ms`, DB 진입 추정 `>=300ms` 8건 `0.55%`), Upstash Redis Smart Gate Fail-Open 경고 `0건`, `/actuator/health` 호출 `0건`, `DB_POOL_MIN_IDLE=0`, 컨테이너 재기동 `0건`으로 Smart Gate·프로브·풀 최소 유휴 설정은 정상이었음.
      - 확정된 단일 근본 원인: 운영 Secret Manager `phill-log-secrets-key:latest`(및 로컬 `.env.prod`)에 **`SCHEDULING_ENABLED=true`**가 남아 있어, 1분 `/tick`으로 24시간 Warm 유지되는 Cloud Run 컨테이너(`yakieum-back-00018-2kx`) 내부의 `@Scheduled` 스레드(`[scheduling-5081]`~`[scheduling-5752]`, 매분 정확히 +1 증가)가 Smart Gate를 우회해 **매 1분 Neon PostgreSQL에 직접 쿼리**를 실행하며 5분 Auto-Suspend를 영구 리셋하고 있었음(부수적으로 새벽 4시 내장 `PillIdentificationSyncService` 244/256페이지 실패 및 `RedisCommandTimeoutException` 8건/일 유발).
    - **운영 즉시 복구**:
      - GCP Secret Manager `phill-log-secrets-key` 새 버전 **`v9`** 등록(`SCHEDULING_ENABLED=false`, `DB_POOL_IDLE_TIMEOUT_MS=30000`, 전체 88개 키 무손실·비밀값 무노출 확인) 및 로컬 `.env.prod` 동일 동기화.
    - **저장소 Fail-Safe 하드닝 (`5f3ba06`, 제품 비즈니스 Java 코드 무변경)**:
      - `src/main/resources/application.yaml` `prod` 프로파일에 `spring.datasource.hikari.minimum-idle: ${DB_POOL_MIN_IDLE:0}`, `idle-timeout: ${DB_POOL_IDLE_TIMEOUT_MS:30000}`, `mfds.pill-identification.sync-on-startup: ${MFDS_PILL_ID_SYNC_ON_STARTUP:false}`, `yakieum.scheduling.enabled: ${SCHEDULING_ENABLED:false}` 기본값 추가.
      - `.env.prod.example` 및 `.md/docs/DEPLOYMENT_GUIDE.md` Step 5·Step 11에 `DB_POOL_IDLE_TIMEOUT_MS=30000` 및 `SCHEDULING_ENABLED=false` 누락 점검 명령(`gcloud logging read`) 보강.
      - `YakieumBackApplicationTests`: `prodProfileEnforcesServerlessScaleToZeroFailSafeDefaults()` 회귀 테스트 추가.
      - `SmtpMailPropertiesImportIntegrationTest`: 로컬 워크스페이스 `.env`의 `SIGNUP_EMAIL_VERIFICATION_REQUIRED=false` 누수를 차단하도록 `tempDir` 격리 `application.yaml` 사본 사용 보강(단언 약화 없음).
    - **CI/CD 자동 배포 및 실운영 검증**:
      - GitHub Actions `deploy-cloudrun.yml` Run `#49081989105` 성공(`Run Tests & Checkstyle` `2m 32s`, `Build Image & Deploy to Cloud Run` `2m 45s`, `Post-deploy health smoke check` 통과).
      - 새 Cloud Run 리비전 **`yakieum-back-00019-q2h`**(트래픽 100%) 실측: `GET https://yakieum-api.ttagyulab.com/api/health` → `200 OK`(`11.8ms`), 2회 연속 분 경계(`16:35`·`16:36` KST) `POST /api/internal/scheduler/tick` → `200 OK`(`90.9ms` / `91.3ms`, Smart Gate HIT), 기동 후 `stdout/stderr` 에러·타임아웃 **`0건`**, 전 리비전 `[scheduling-*]` 내장 스케줄러 실행 **`0건`** 확인.
  - **진행 중 실패·판단 이력**:
    - 로컬 전체 회귀 중 백그라운드 IntelliJ JPS 자동 빌드가 `:clean` 직후 `build/classes/java/main`과 `build/resolvedMainClassName`에 경합해 2회 빌드 실패가 발생했으나, 0바이트 `resolvedMainClassName` 정리 후 JPS 유휴 상태에서 `--rerun` 전체 재실행으로 정상 검증함.
    - 전체 회귀 중 `SmtpMailPropertiesImportIntegrationTest.prodProfileEnablesSignupEmailVerificationRequiredByDefault` 1건 실패를 추적해, 12월 4일 로컬 `.env:132`에 추가된 `SIGNUP_EMAIL_VERIFICATION_REQUIRED=false`가 `application.yaml`의 `optional:file:.env[.properties]`를 통해 누수되는 테스트 환경 격리 결함임을 확인하고 `tempDir` 격리 사본으로 해소함(단언 원형 보존).
  - **검증 명령·범위 및 증거**:
    - 로컬 Gradle 회귀(GraalVM JDK 25): `.\gradlew.bat compileTestJava --rerun resolveMainClassName --rerun checkstyleMain --rerun checkstyleTest --rerun test --rerun check jacocoTestReport --rerun bootJar --rerun --no-daemon` → **BUILD SUCCESSFUL (1m 13s)**; JUnit **103개 클래스 / 467개 테스트 100% 통과**(`failures=0, errors=0, skipped=0`), Checkstyle `main 0건 / test 0건`, JaCoCo Line `91.53%` / Instruction `92.69%` / Branch `72.60%`, `bootJar` `94.74 MB`.
    - 운영 배포·실측 증거: Secret Manager `phill-log-secrets-key:v9`, GitHub Actions Run `#49081989105`(`5f3ba06`), Cloud Run 리비전 `yakieum-back-00019-q2h`(트래픽 100%, `16:35`/`16:36` KST `/tick` `200 OK`, `[scheduling-*]` `0건`, `ERROR` `0건`).
    - 문서·파일 품질 감사: 변경 파일 전량 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출·상대 링크 무결성 확인.
  - **미실행 사항**:
    - Neon Console Monitoring 대시보드에서의 실제 `Idle (Suspended)` 전환 및 24시간 후 일일 CU-hours 감소량(`~6 → ~0.23 CU-hours/일`) 확인은 Neon 웹 콘솔 접근 권한이 있는 사용자가 사후 확인함.
