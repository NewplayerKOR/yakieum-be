# TASKS_PHASE_17.md - Phase 17 완료 작업 원문 보관

- **대상 Phase**: Phase 17 (서버리스 알림 파이프라인 정상화 — GCP Cloud Scheduler 무료 3 Job 트리거, Upstash Redis Smart Gate, Cloud Run 응답 전 완료 대기, Web Push `Encoding.AES128GCM`·`Urgency: HIGH` 표준화 및 테스트 알림 진단 API)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P17-PM-01` Phase 17 서버리스 알림 파이프라인 정상화 `SRS.md`/`API_SPEC.md` v2.1.0 개정, Phase 17 WBS 할당 및 프론트엔드 계약 문서 동기화
  - **Phase**: Phase 17
  - **담당**: PM
  - **우선순위**: P0
  - **완료일**: 2026-11-26
  - **목표**:
    1. 운영 실측 진단 결과(프론트엔드 VAPID·`fcm.googleapis.com` 구독 정상이나 운영 `SCHEDULING_ENABLED=false`·Cloud Run `min-instances=0`/CPU Throttling으로 `reminder_sent=false`, `notification_logs=0건`, `WebPushEventListener` 비동기 미대기, `VapidWebPushSender` 구형 `Encoding.AESGCM` 기본값, `alarmEnabled` 미필터)를 반영해 서버리스 월 $0 알림 아키텍처 요구사항을 `SRS.md` v2.1.0(`5.18`절)에 확정한다.
    2. `API_SPEC.md` v2.1.0에 신규 4개 엔드포인트(`POST /api/v1/notifications/test`, `POST /api/internal/scheduler/{tick,daily-maintenance,low-stock}`, 합계 68개) 및 Rate Limit·`X-Scheduler-Secret` Fail-Closed 인증 계약을 추가한다.
    3. `TASKS.md` Backlog에 Phase 17 실행 WBS 4건(`TASK-P17-DEV-01`, `TASK-P17-DEV-02`, `TASK-P17-QA-01`, `TASK-P17-PM-02`)을 등록하고 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`를 v2.1.0 계약 기준으로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v2.1.0(`5.18`절) 및 `API_SPEC.md` v2.1.0(68개 API·33개 `ErrorCode` 유지)에 서버리스 트리거·Redis Smart Gate·`AES128GCM`·응답 전 대기·테스트 알림 계약이 반영된다.
    - `TASKS.md` Backlog에 Phase 17 DEV/QA/PM 작업 4건이 등록되고 `Recent Completions` 최대 5건 규칙 및 `TASKS_PHASE_17.md` 보관 링크가 유지된다.
    - `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`가 v2.1.0으로 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `SRS.md` v2.1.0(`5.18`절 신설), `API_SPEC.md` v2.1.0(`10.10`절 및 `15`절 3종 신설, 68개 엔드포인트), `TASKS.md`(Phase 17 WBS 4건 할당·최근 완료 5건 유지·Phase 17 아카이브 연결), `archive/TASKS_PHASE_17.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md` 동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 백엔드·프론트엔드 수정 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=4`·`src/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (코드 구현 및 테스트·실서버 검증은 `TASK-P17-DEV-01`~`DEV-02` 및 `TASK-P17-QA-01`에서 수행).

---

- [x] `TASK-P17-DEV-01` 서버리스 알림 스케줄러 HTTP 트리거 3종(`/api/internal/scheduler/{tick,daily-maintenance,low-stock}`), `X-Scheduler-Secret` 보안 인가, Upstash Redis Smart Gate 및 `alarmEnabled` 필터 구현
  - **Phase**: Phase 17
  - **담당**: DEV
  - **우선순위**: P0
  - **완료일**: 2026-11-26
  - **GitHub Issue**: [#64](https://github.com/NewplayerKOR/yakieum-be/issues/64)
  - **목표**:
    1. `SchedulingTriggerProperties`(`yakieum.scheduling.trigger-secret`, `due-cache-enabled`)와 `SecurityConfig` 내 `/api/internal/scheduler/**` 전용 상수 시간(`MessageDigest.isEqual`) `X-Scheduler-Secret` 인가(시크릿 미설정·불일치 시 Fail-Closed `403`)를 구현한다.
    2. `SchedulerDueCacheService`(Upstash Redis 키 `yakieum:scheduler:next-due-epoch-sec`, Fail-Open) 및 `InternalSchedulerController`(`tick`, `daily-maintenance`, `low-stock`)를 구현해 `tick` 유휴 시 DB 트랜잭션·JPA 호출 없이 즉시 `200 OK { skipped: true }`를 반환하여 Neon 자동 절전을 보호한다.
    3. `IntakeLogRepository.findPendingDueForReminder`에 `schedule.alarmEnabled = true AND schedule.active = true` 필터를 추가하고, `IntakeNotificationBatchService.computeNextDueTime(now)`(정시·스누즈·미복용 마감·다음 자정 KST 중 최솟값) 및 스케줄/복약/프로필/일일생성 변경 시 Smart Gate 캐시 무효화 훅을 연동한다.
  - **완료 기준 (DoD)**:
    - `X-Scheduler-Secret` 누락/불일치/미설정 시 `403`, 정상 시크릿 시 `200` 응답 확인.
    - Redis Smart Gate 히트 시 `IntakeLogRepository`/DB 호출 0회(Zero-DB), 미스·도래·Redis 장애(Fail-Open) 시 정상 배치 실행 및 다음 도래 시각 갱신 단위/통합 테스트 통과.
    - `alarmEnabled = false` 스케줄이 정시 알림 대상에서 제외됨을 테스트로 검증.
    - `.\gradlew.bat check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).
  - **실제 결과**:
    - `SchedulingTriggerProperties` 신설 및 `SecurityConfig`에 `/api/internal/scheduler/**` 전용 `MessageDigest.isEqual` 상수 시간 검증 + 익명 요청 `403 Forbidden` 라우팅 구현(시크릿 미설정·누락·불일치 시 JWT 유무와 무관하게 Fail-Closed `403`, 기존 `/actuator/**`·`/api/v1/**` `401` 및 `ErrorCode` 33개 유지).
    - `SchedulerDueCacheService`(`yakieum:scheduler:next-due-epoch-sec`, TTL `min(6시간, 잔여)`, Fail-Open), `SchedulerLockManager.executeWithLockFailOpen`(Redis 장애 시 알림 누락 방지, 타 인스턴스 보유 시 스킵), `InternalSchedulerController` + 응답 DTO 3종(`SchedulerTickResponse`, `DailyMaintenanceResponse`, `LowStockTriggerResponse`)을 컨트롤러 `@Transactional` 없이 구현해 유휴 `tick` Zero-DB 보장.
    - `IntakeLogRepository.findPendingDueForReminder`에 `JOIN FETCH l.schedule s`, `s.alarmEnabled = true AND s.active = true` 필터 및 다음 도래 시각 산출용 경량 쿼리 3종(`findEarliestPendingReminderTime`, `findEarliestSnoozeReminderTime`, `findPendingMissedDeadlinesBefore`)을 추가함.
    - `IntakeNotificationBatchService.computeNextDueTime(now)`(정시·스누즈·미복용 마감·다음 자정 KST 최솟값) 및 `SchedulerDueCacheInvalidationEvent`·`SchedulerDueCacheEventListener`(`AFTER_COMMIT`)를 `IntakeScheduleService`, `IntakeLogService`, `ProfileService`, `DashboardService`, `IntakeNotificationBatchService`에 연동함.
  - **검증 범위 및 증거**:
    - 실행 명령: `.\gradlew.bat clean compileJava compileTestJava checkstyleMain checkstyleTest --no-daemon`, `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun bootJar --rerun --no-daemon`.
    - 결과: Checkstyle(`main`/`test`) **0건**, JUnit **90개 클래스 / 398개 테스트 100% 통과**(`failures=0, errors=0, skipped=0` — 신규 `SchedulerDueCacheServiceTest`, `InternalSchedulerControllerTest`, `Phase17ServerlessSchedulerIntegrationTest` 및 확장 `IntakeNotificationBatchServiceTest`, `RedisSchedulerLockManagerTest` 포함), JaCoCo Line **91.25%** (`6619/7254`) / Instruction **92.44%** (`31274/33831`) / Branch **72.04%** (`2700/3748`), `bootJar`(`yakieum-back-0.0.1-SNAPSHOT.jar`, `86.79 MB`), 변경 파일 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인.
  - **미실행 사항**: 로컬 Docker PostgreSQL 18 + Redis 7 `prod` 실기동 스모크 및 `FEATURES.md` 현행화는 후속 `TASK-P17-QA-01`에서 독립 수행.

---

- [x] `TASK-P17-DEV-02` `VapidWebPushSender` `Encoding.AES128GCM`·`Urgency: HIGH` 표준화·단위 테스트, `WebPushEventListener` Cloud Run 제한 시간 대기, `POST /api/v1/notifications/test` 진단 API 및 배포 가이드 갱신
  - **Phase**: Phase 17
  - **담당**: DEV
  - **우선순위**: P0
  - **완료일**: 2026-11-26
  - **GitHub Issue**: [#65](https://github.com/NewplayerKOR/yakieum-be/issues/65)
  - **목표**:
    1. `VapidWebPushSender`가 구형 `Encoding.AESGCM` 대신 `Encoding.AES128GCM` + `Urgency.HIGH` 헤더로 발송하고, 4xx/5xx 실패 시 응답 본문 요약(최대 300자, 민감정보 제외)을 로깅하도록 개선하며 실제 P-256 키쌍 기반 `VapidWebPushSenderTest` 단위 테스트를 신설한다.
    2. `WebPushProperties`에 `awaitDispatchTimeoutMs`(`VAPID_AWAIT_DISPATCH_TIMEOUT_MS`, 기본 `8000`ms)를 추가하고 `WebPushEventListener`가 Virtual Threads 병렬 발송 결과를 제한 시간 내 대기(타임아웃 시 경고 로그 후 예외 격리)하도록 수정해 Cloud Run CPU 동결 중단 문제를 해소한다.
    3. `POST /api/v1/notifications/test`(인증 사용자 활성 구독 즉시 진단 발송, `TEST_NOTIFICATION` 유형으로 `notification_logs` 미적재, `NotificationTestResponse` 반환, `RateLimitFilter` 사용자당 분당 5회 제한)를 구현한다.
    4. `application.yaml`, `.env.prod.example`, `.md/docs/DEPLOYMENT_GUIDE.md`(Step 11: `SCHEDULER_TRIGGER_SECRET` 등록 및 GCP Cloud Scheduler 무료 3 Job 생성·검증 가이드)를 갱신한다.
  - **완료 기준 (DoD)**:
    - `VapidWebPushSenderTest`, `WebPushEventListenerTest`, `NotificationControllerTest`(`POST /api/v1/notifications/test` 및 Rate Limit) 신규/확장 테스트 통과.
    - `.env.prod.example` 및 `DEPLOYMENT_GUIDE.md`에 실제 시크릿 값 미노출, UTF-8(No BOM)·`CJK=0` 준수.
    - `.\gradlew.bat check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).
  - **실제 결과**:
    - `VapidWebPushSender`를 `Notification.builder().urgency(Urgency.HIGH)` 및 `pushService.send(notification, Encoding.AES128GCM)` 규격으로 표준화하고 `EntityUtils` 기반 4xx/5xx 응답 본문 300자 요약 로깅(민감정보 미출력)을 추가했으며, 실제 BouncyCastle P-256 키쌍 + 인프로세스 `HttpServer`로 실제 와이어 헤더(`Content-Encoding: aes128gcm`, `Urgency: high`, `TTL: 3600`, `Authorization: vapid ...`)를 검증하는 `VapidWebPushSenderTest`를 신설함.
    - `WebPushProperties.awaitDispatchTimeoutMs`(기본 `8000`ms)와 `WebPushEventListener`의 `CompletableFuture.get(timeoutMs, MILLISECONDS)` 제한 시간 대기·예외 격리를 구현하고 `WebPushEventListenerTest`로 검증함.
    - `NotificationTestResponse`, `WebPushNotificationService.sendTestNotification`(방해 금지 시간대 우회 발송, `TEST_NOTIFICATION`으로 `notification_logs` 미적재, `404`/`410 GONE` 즉시 비활성화), `NotificationController` `POST /api/v1/notifications/test` 및 `RateLimitProperties`·`RateLimitFilter`(계정별 분당 5회, `429 COMMON_TOO_MANY_REQUESTS`)를 구현함.
    - `application.yaml`, `.env.example`, `.env.prod.example`, `.md/docs/DEPLOYMENT_GUIDE.md`(Step 11: GCP Cloud Scheduler 무료 3 Job + Smart Gate 검증 가이드)를 실제 시크릿 미노출 상태로 갱신함.
  - **검증 범위 및 증거**:
    - 실행 명령: `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun bootJar --rerun --no-daemon`.
    - 결과: Checkstyle(`main`/`test`) **0건**, JUnit **90개 클래스 / 398개 테스트 100% 통과**(`VapidWebPushSenderTest`, `WebPushEventListenerTest`, `NotificationControllerTest`, `WebPushNotificationServiceTest`, `Phase09SecurityHardeningIntegrationTest`, `Phase17ServerlessSchedulerIntegrationTest` 전체 통과), JaCoCo Line **91.25%** / Instruction **92.44%** / Branch **72.04%**, 변경 파일 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·실제 시크릿 미노출 확인.
  - **미실행 사항**: 실제 브라우저 단말 VAPID 푸시 수신 및 Cloud Scheduler 운영 Job 연동 검증은 `TASK-P17-QA-01` 및 `DEPLOYMENT_GUIDE.md` Step 11 운영 절차에서 수행.

---

- [x] `TASK-P17-QA-01` Phase 17 서버리스 알림 파이프라인 전체 회귀, Smart Gate Zero-DB·`AES128GCM`·테스트 알림 실기동 검증 및 `FEATURES.md` 현행화
  - **Phase**: Phase 17
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-26
  - **대상 브랜치 / 리비전**: `feat/task-p18-dev-01-02` (`6dcd50b`, `main` `4074507` Phase 17 병합분 포함)
  - **목표**: `TASK-P17-DEV-01`~`DEV-02` 구현 결과에 대해 전체 Gradle 회귀(`check`, `jacocoTestReport`, `bootJar`)와 로컬 PostgreSQL 18 + Redis 7 `prod`(`ddl-auto: validate`) 실기동 스모크(`/api/internal/scheduler/{tick,daily-maintenance,low-stock}` 시크릿 인증·Redis Smart Gate `skipped=true`/`false` 분기·`POST /api/v1/notifications/test` 진단 응답·`alarmEnabled=false` 제외)를 검증하고 `FEATURES.md`를 현행화한다.
  - **완료 기준 (DoD)**:
    - `.\gradlew.bat check jacocoTestReport bootJar --no-daemon` 전체 테스트 100% 통과(Checkstyle 0건, JaCoCo 회귀 없음).
    - 로컬 `prod` 프로파일 실서버 스모크에서 `403`/`200` 시크릿 차단, Smart Gate 스킵·무효화·도래 발송, `notification_logs` 적재 및 잔여 QA 데이터 0건 확인.
    - `FEATURES.md`에 Phase 17 알림 진단·서버리스 트리거 명세 반영 및 `TASKS_PHASE_17.md` 원문 보관 완료.
  - **실제 결과**:
    - **전체 Gradle 독립 회귀 및 `bootJar` 빌드 검증 (JDK 25)**:
      - 실행 명령: `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun check jacocoTestReport --rerun bootJar --rerun --no-daemon` → **BUILD SUCCESSFUL (1m 3s)**.
      - JUnit(`build/test-results/test/TEST-*.xml`): **95개 클래스 / 421개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`; Phase 17 핵심 10개 테스트 클래스 / 54개 테스트 전량 통과 포함: `Phase17ServerlessSchedulerIntegrationTest` 7, `InternalSchedulerControllerTest` 1, `SchedulerDueCacheServiceTest` 5, `VapidWebPushSenderTest` 4, `WebPushEventListenerTest` 4, `NotificationControllerTest` 11, `WebPushNotificationServiceTest` 7, `IntakeNotificationBatchServiceTest` 8, `RedisSchedulerLockManagerTest` 3, `Phase09SecurityHardeningIntegrationTest` 4).
      - Checkstyle(`build/reports/checkstyle/{main,test}.xml`): `main` **0건**, `test` **0건**.
      - JaCoCo(`build/reports/jacoco/test/jacocoTestReport.xml`): Line **91.41% (7002/7660)**, Instruction **92.59% (33067/35714)**, Branch **71.87% (2892/4024)** (Phase 16 90.77% 및 Phase 17 DEV 91.25% 대비 회귀 없음).
      - `bootJar`: `build/libs/yakieum-back-0.0.1-SNAPSHOT.jar` (`94.7 MB`).
    - **로컬 PostgreSQL 18 + Redis 7 + 실 `VapidWebPushSender` `prod`(`ddl-auto: validate`) 실기동 스모크 검증 (47/47 PASS)**:
      - 기동 환경: 임시 클린 DB `yakieum_p17_qa`(기존 로컬 `phillog`·`yakieum` DB 보존) + 로컬 Redis 7(`yakieum-redis`) + JDK 25 인프로세스 루프백 Push 게이트웨이(임시 NIST P-256 키쌍 생성, `/push/ok` 201 · `/push/gone` 410), `SPRING_PROFILES_ACTIVE=prod`, `DB_POOL_MIN_IDLE=0`, `SCHEDULING_ENABLED=false`, `SCHEDULER_DUE_CACHE_ENABLED=true`, `RATE_LIMIT_ENABLED=true`, `VAPID_ENABLED=true`, `VAPID_AWAIT_DISPATCH_TIMEOUT_MS=8000`.
      - 헬스·스키마 검증: `GET /api/health` → `200 OK` (`yakieum-back`), `GET /actuator/health` → `200 OK` (`UP`, `show-details: never` 상세 미노출), Flyway 6개 마이그레이션 클린 적용 및 `ddl-auto: validate` 통과.
      - 내부 스케줄러 `X-Scheduler-Secret` Fail-Closed 인가: `/tick`·`/daily-maintenance`·`/low-stock` 헤더 누락·오류 시크릿·유효 JWT+오류 시크릿 전량 **`403 Forbidden`** 차단, 정상 시크릿(무JWT) **`200 OK`**.
      - Upstash Redis Smart Gate Zero-DB 스킵 및 `AFTER_COMMIT` 무효화: 1회차 `/tick` 실행(`skipped=false`, `lockAcquired=true`, `nextDueEpochSec=1795705200`) 후 실 Redis 7 키 `yakieum:scheduler:next-due-epoch-sec` 저장(`TTL=2635s <= 21600s`) 확인 → 직후 2회차 `/tick` 즉시 **`skipped=true`, `lockAcquired=false`** Zero-DB 반환 확인 → 스케줄 생성 커밋 직후 Redis 키 즉시 삭제(`EXISTS=0`) 확인.
      - `POST /api/v1/notifications/test` 실 `VapidWebPushSender` 와이어·진단·Rate Limit 검증: 방해 금지(`00:00~23:59`) 활성 + `/push/ok`·`/push/gone` 2개 구독 상태에서 1회차 호출 → `200 OK`(`vapidEnabled=true`, `pushEnabled=true`, `quietHoursActive=true`, `activeSubscriptionCount=2`, `sentCount=1`, `failedCount=0`, `goneCount=1`, `X-RateLimit-Limit=5`, `X-RateLimit-Remaining=4`), 루프백 Push 게이트웨이 실 와이어 헤더 **`Content-Encoding: aes128gcm`**, **`Urgency: high`**, **`TTL: 3600`**, **`Authorization: vapid t=..., k=...`**, 346B 암호문(평문 미노출) 확인, `notification_logs=0`건 미적재 및 `410 GONE` 구독 즉시 자동 비활성화(활성 2→1) 확인, 2~5회차 `200 OK` 후 6회차 **`429 COMMON_TOO_MANY_REQUESTS`**(`Retry-After: 59`) 확인.
      - 도래 알림 발송·`alarmEnabled=false` 제외·Cloud Run 제한 시간 대기·`notification_logs` 적재·`low-stock`·`daily-maintenance` 검증: 도래 시각(`now - 2분`) 동일 스케줄 2건(`alarmEnabled=true` vs `alarmEnabled=false`) 등록 후 `/tick` → `remindersSent=1`, `missedCount=0`, `/tick` HTTP 응답 반환 전 루프백 Push 수신(`6→7`, `AES128GCM` + `Urgency: high`), DB `intake_logs.reminder_sent`(`alarmEnabled=true → t`, `alarmEnabled=false → f`), `notification_logs` `INTAKE_REMINDER` 1건 적재(`unreadCount=1`), 후속 `/tick` 즉시 `skipped=true` 재진입 확인; `/low-stock` → `lockAcquired=true`, `alertCount=1`, `LOW_STOCK_ALERT` 응답 전 수신 및 `unreadCount=2` 확인; `/daily-maintenance` → `200 OK` 및 Redis Smart Gate 키 무효화(`EXISTS=0`) 확인.
      - QA 데이터 정리: `DELETE /api/v1/users/me` → `200 OK`, 7개 테이블 잔여 QA 행 **0건** 확인 후 임시 DB `yakieum_p17_qa` 삭제 및 Redis QA 키 정리 완료.
    - `FEATURES.md` 기능 카탈로그(`Notification`·`Scheduler`) 및 Changelog에 Phase 17 명세·검증 결과 현행화 완료.
  - **진행 중 실패·판단 이력**:
    - 최초 스모크 실행 시 로컬 `.env`의 `ACTUATOR_HEALTH_SHOW_DETAILS=always`가 기본값(`never`)을 덮어쓴 점과 Windows PowerShell 5.1 `Invoke-WebRequest`가 `429` 오류 응답 본문을 `$_.ErrorDetails.Message`로 선소비하는 스크립트 특성을 확인해 스모크 스크립트를 보정한 뒤 47/47 전량 통과를 재확인함(제품 결함 없음).
    - 기존 로컬 `yakieum` DB(현재 Flyway `V1`~`V5`)를 후속 `TASK-P18-QA-01`의 `V5→V6` 증분 마이그레이션 검증용으로 원형 보존하기 위해 별도 클린 임시 DB(`yakieum_p17_qa`)를 생성·검증·폐기함.
  - **검증 범위 및 증거**:
    - 독립 Gradle 재실행(`95개 클래스 / 421개 테스트` 100% 통과, Checkstyle `0`건, JaCoCo Line `91.41%`, `bootJar` `94.7 MB`), 로컬 PostgreSQL 18 + Redis 7 + 실 `VapidWebPushSender` `prod` 실기동 스모크 47/47 통과(`users=0`, 임시 DB·Redis 키 정리), 제품 소스 코드(`src/main/`, `src/test/`) 무변경, 수정 문서 3종(`FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_17.md`) UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료.
  - **미실행 사항**:
    - 실 운영 GCP Cloud Run(`yakieum-back`) Secret Manager(`SCHEDULER_TRIGGER_SECRET`, `VAPID_ENABLED=true`) 반영, GCP Cloud Scheduler 무료 3 Job 생성 및 실 모바일/데스크톱 브라우저 단말(FCM/APNs) 종단 간 수신 확인은 운영 배포 및 `DEPLOYMENT_GUIDE.md` Step 11 절차(프론트엔드 Phase 19 포함)에서 수행.
    - Phase 17 최종 문서 검수·`SRS.md`/`API_SPEC.md` 완료 전환 및 릴리스 마감은 후속 `TASK-P17-PM-02`에서 수행.

---

- [x] `TASK-P17-PM-02` Phase 17 최종 검수, 백엔드·프론트엔드 활성 문서 최종 동기화 및 릴리스 마감
  - **Phase**: Phase 17
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-27
  - **선행 조건**: `TASK-P17-QA-01` 완료
  - **목표**: `TASK-P17-DEV-01`~`QA-01` 산출물과 검증 증거를 최종 검수하고, `SRS.md`, `API_SPEC.md`(구현 예정 → 구현·검증 완료 상태 전환), `README.md`, `FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_17.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`를 완료 상태로 최종 동기화해 Phase 17을 마감한다.
  - **완료 기준 (DoD)**:
    - `TASKS.md` Phase 17 항목 완료 처리, `Recent Completions` 최대 5건 및 `TASKS_PHASE_17.md` 아카이브 링크 정합성 확인.
    - 수정 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 3줄 치환 외 100% 일치 확인.
  - **실제 결과**:
    - 코드·계약 최종 검수: `InternalSchedulerController`(3종 `/tick`·`/daily-maintenance`·`/low-stock`), `SecurityConfig`(`MessageDigest.isEqual` 상수 시간 Fail-Closed `403`), `SchedulerDueCacheService`(`yakieum:scheduler:next-due-epoch-sec`), `IntakeLogRepository`(`alarmEnabled=true`), `VapidWebPushSender`(`AES128GCM`·`Urgency.HIGH`), `WebPushProperties`(`awaitDispatchTimeoutMs`), `NotificationController` `POST /api/v1/notifications/test` 및 `NotificationTestResponse`, `DEPLOYMENT_GUIDE.md` Step 11이 `SRS.md` `5.18`절 및 `API_SPEC.md` `10.10`/`15`절 계약과 100% 일치함을 확인함.
    - 백엔드·프론트엔드 활성 문서 최종 동기화: `SRS.md`(`5.18`절 완료 전환), `API_SPEC.md`(`10.10`/`15`절·요약표·Rate Limit·구현 상태 안내 완료 전환), `README.md`(Phase 17 완료 로드맵 반영), `FEATURES.md`(Changelog 추가), `TASKS.md`, `archive/TASKS_PHASE_17.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`를 완료 상태로 일괄 동기화함(`TASK-P18-PM-02`와 합쳐 최종 v2.2.0 마감).
  - **검증 범위 및 증거**:
    - 대상 리비전: `6dcd50b` (`origin/main` `64554e0`과 코드 diff 0건 확인).
    - PM 독립 Gradle 재검증(JDK 25): `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun --no-daemon` → **BUILD SUCCESSFUL (1m 4s)**; JUnit **95개 클래스 / 421개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`), Checkstyle `main`/`test` **0건**, JaCoCo Line **91.38% (7000/7660)** / Instruction **92.56% (33058/35714)** / Branch **71.87% (2892/4024)**, `bootJar` `94.70 MB`.
    - 문서 무결성 검증: 수정 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md` 참조 치환 3줄(`API_SPEC_DIFF_LINES=6`) 외 100% 일치, `Phase 17 예정` 잔존 0건, `TASKS.md` `OPEN_BACKLOG=0`/`RECENT=5`, `src/` 및 과거 아카이브 `TASKS_PHASE_01`~`16` 무변경 확인 완료.
  - **미실행 사항**: 실 운영 GCP Cloud Run Secret Manager(`SCHEDULER_TRIGGER_SECRET`, `VAPID_ENABLED=true`) 반영·Cloud Scheduler 3 Job 생성 및 프론트엔드 Phase 19 연동은 운영 배포·프론트엔드 세션에서 수행함.
