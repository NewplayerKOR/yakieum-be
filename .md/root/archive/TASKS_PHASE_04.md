# TASKS_PHASE_04.md - Phase 04 완료 보관 기록

본 문서는 `TASKS.md`의 Phase 04 완료 작업 원문과 검증 근거를 보관한다.

---

- [x] `TASK-P04-DEV-01` PWA Web Push 구독 관리 및 Java 25 Virtual Threads 기반 비동기 알림 발송 서비스 구현
  - 우선순위: P1
  - Phase: 04
  - 담당: DEV
  - 선행 조건: `TASK-P03-DEV-04`
  - 완료일: 2026-11-13
  - 목표: 클라이언트(PWA)의 Web Push Subscription(Endpoint, p256dh, auth 키)을 등록·관리하고, Java 25 Virtual Threads를 활용해 대량의 복약 알림을 비동기로 발송하는 인프라를 구현한다.
  - 구현 결과:
    - Web Push 구독 엔티티/저장소: `PushSubscription`(`push_subscriptions` 테이블, `endpoint` Unique 제약 및 `(user_id, active)` 복합 인덱스) 및 `PushSubscriptionRepository`(`findActiveEnabledByUserIds` `JOIN FETCH` 쿼리 포함) 구현.
    - 구독 관리 API: `NotificationController`, `PushSubscriptionService` 구현 (`POST /api/v1/notifications/subscriptions` 등록/Upsert 및 재활성화, `DELETE /api/v1/notifications/subscriptions` 멱등 비활성화).
    - Virtual Threads 비동기 발송 인프라: `NotificationConfig`(`notificationExecutor`: `Executors.newVirtualThreadPerTaskExecutor()`), `WebPushSender` 인터페이스, `MockWebPushSender`(`web-push.vapid.enabled=false` 기본), `VapidWebPushSender`(`web-push:5.1.2` + `BouncyCastleProvider` 기반 암호화·VAPID 발송, `404`/`410` 시 `GONE` 반환), `WebPushNotificationService`(Virtual Threads 병렬 발송 및 `GONE` 구독 자동 비활성화) 구현.
  - 검증 범위 및 결과:
    - 신규 테스트 4개 클래스 11개 케이스 작성 (`PushSubscriptionRepositoryTest` 1건, `PushSubscriptionServiceTest` 4건, `WebPushNotificationServiceTest` 2건, `NotificationControllerTest` 4건).
    - `$env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"; .\gradlew.bat clean test check --no-daemon` 실행 결과 `BUILD SUCCESSFUL`, 전체 33개 테스트 클래스 137개 케이스 100% 통과(통과 137, 실패 0, 오류 0, 건너뜀 0).
  - 미실행/유의 사항:
    - 실제 VAPID 키를 이용한 외부 브라우저 Push 서버(`fcm.googleapis.com` 등) 실발송 테스트는 `VAPID_ENABLED=false` 환경에서 `MockWebPushSender`로 대체됨.

- [x] `TASK-P04-DEV-02` 자정 로그 선생성, 정시/Snooze 알림 및 미복용(`MISSED`) 자동 판정·보호자 케어 알림 스케줄러 구현
  - 우선순위: P1
  - Phase: 04
  - 담당: DEV
  - 선행 조건: `TASK-P04-DEV-01`
  - 완료일: 2026-11-13
  - 목표: 자정(`00:00`) 일일 `IntakeLog` 선생성 배치, 정시 복약 알림, `nextSnoozeAt` 도래 재알림, 그리고 `scheduledDateTime + missedThresholdMinutes` 경과 시 `MISSED` 자동 전환 및 보호자(`ProfileShare.receiveMissedAlert == true`) 알림 스케줄러를 구현한다.
  - 구현 결과:
    - 스케줄링 설정 및 분산 락: `SchedulingConfig`(`@EnableScheduling`, `test` 프로파일 비활성화 격리) 및 `RedisSchedulerLockManager`(`SET NX EX` + Lua 스크립트 안전 해제) 구현.
    - 중복 알림 방지 및 쿼리 보강: `IntakeLog`에 `reminder_sent`, `snooze_reminder_sent` 플래그 추가, `IntakeScheduleRepository.findAllActiveWithProfileAndMedication()` 및 `IntakeLogRepository`의 정시·Snooze·MISSED 후보 조회 쿼리 추가.
    - 배치 서비스 및 크론 스케줄러: `IntakeNotificationBatchService` 및 `IntakeReminderScheduler`(`0 0 0 * * *` 자정 선생성, `0 * * * * *` 1분 주기 정시/Snooze 발송 및 `Profile.missedThresholdMinutes` 경과 시 `MISSED` 전환·`ProfileShare(ACCEPTED, receiveMissedAlert=true)` 보호자 케어 알림 발송) 구현.
  - 검증 범위 및 결과:
    - 신규 단위 테스트 2개 클래스 5건 추가 (`RedisSchedulerLockManagerTest` 2건, `IntakeNotificationBatchServiceTest` 3건).
    - `$env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"; .\gradlew.bat test check --no-daemon` 실행 결과 `BUILD SUCCESSFUL`, 전체 35개 테스트 클래스 142개 케이스 100% 통과(통과 142, 실패 0, 오류 0, 건너뜀 0).
  - 미실행/유의 사항:
    - 실제 Redis 서버를 띄운 다중 인스턴스 동시 크론 경합 테스트는 로컬 단위 테스트(`StringRedisTemplate` Mock)로 검증되었으며, 실제 VAPID Push 발송은 `MockWebPushSender`로 대체됨.

- [x] `TASK-P04-DEV-03` 프로필별 월간 복약 캘린더 및 복약 순응도(Adherence Rate) 통계 리포트 API 구현
  - 우선순위: P2
  - Phase: 04
  - 담당: DEV
  - 선행 조건: `TASK-P03-DEV-04`
  - 완료일: 2026-11-13
  - 목표: 기간별(주간/월간) 일자별 복약 달성 현황(캘린더 요약)과 약물별·전체 복약 순응도(`TAKEN / 전체 대상 로그` 비율, `MISSED`/`SKIPPED` 집계) 통계 API를 구현한다.
  - 구현 결과:
    - Repository 기간 조회 쿼리: `IntakeLogRepository.findAllWithMedicationByProfileIdAndScheduledDateBetween` (`JOIN FETCH l.medication`) 추가.
    - 통계 DTO 및 서비스: `DailyCalendarBadge`, `MonthlyCalendarDayResponse`, `MonthlyIntakeCalendarResponse`, `MedicationAdherenceResponse`, `AdherenceStatisticsResponse`, `IntakeStatisticsService` 구현.
    - API 엔드포인트:
      - `GET /api/v1/profiles/{profileId}/intake-logs/calendar?year=...&month=...` (`IntakeLogController`) — 1일~말일 전체 일자 요약 및 `ALL_TAKEN`/`PARTIAL`/`HAS_MISSED`/`NONE` 배지 산출
      - `GET /api/v1/profiles/{profileId}/statistics/adherence?startDate=...&endDate=...` (`IntakeStatisticsController`) — 전체 및 약물별 순응도 집계
  - 검증 범위 및 결과:
    - 신규 테스트 6건 추가 (`IntakeStatisticsServiceTest` 3건, `IntakeStatisticsControllerTest` 2건, `IntakeLogControllerTest` 캘린더 테스트 1건).
    - `$env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"; .\gradlew.bat test check --no-daemon` 실행 결과 `BUILD SUCCESSFUL`, 전체 37개 테스트 클래스 148개 케이스 100% 통과(통과 148, 실패 0, 오류 0, 건너뜀 0).
  - 미실행/유의 사항:
    - 실제 PostgreSQL 환경에서의 대량 이력 통계 쿼리 성능 프로파일링은 미실행(H2 PostgreSQL 모드 및 단위 테스트로 검증 완료).

---

## [x] `TASK-P04-QA-01` 미복용(`MISSED`) 자동 전환·Snooze 스케줄러 및 전체 사용자 플로우 E2E 회귀 검증

- **우선순위**: P1
- **Phase**: 04
- **담당**: QA_DEVOPS
- **선행 조건**: `TASK-P04-DEV-02`, `TASK-P04-DEV-03` (완료)
- **완료일**: 2026-11-13
- **목표**: 스케줄러의 미복용 자동 판정 및 보호자 케어 알림 발송, 통계 집계 정확성, 그리고 Phase 01~04 전체 기능의 회귀 테스트를 수행한다.
- **완료 기준(DoD)**:
  - [x] 유예 시간(`missedThresholdMinutes`) 경과 시 `MISSED` 상태 전환 및 `receiveMissedAlert = true` 보호자 대상 알림 트리거 검증 완료
  - [x] 월간 캘린더 및 복약 순응도 통계 수치 정합성 검증 완료
  - [x] 전체 테스트 스위트(`./gradlew test`) 100% 통과 및 검증 보고서 기록 완료

### 진행 결과 및 판단 이력
1. **PWA Web Push 구독 라이프사이클, 자정 선생성, 정시/Snooze 복약 알림 및 만료(`GONE`) 구독 자동 비활성화 E2E 검증 (`NotificationSchedulerStatisticsIntegrationTest.webPushSubscriptionLifecycleMaterializeDueRemindersAndGoneDeactivation`)**:
   - `POST /api/v1/notifications/subscriptions`로 2개 단말(유효 단말 + 만료 예정 단말) 구독 등록 및 동일 `endpoint` 재등록 시 Upsert 갱신을 검증함.
   - `IntakeNotificationBatchService.materializeDailyIntakeLogs` 자정 일괄 선생성(1건 생성) 및 재실행 시 중복 방지(0건)를 검증함.
   - 정시 도래 시 `processDueReminders`가 Java 25 Virtual Threads(`notificationExecutor`)를 통해 `WebPushSender`를 비동기 호출하고 `reminderSent = true`로 중복 발송을 차단하며, `PushSendStatus.GONE`(`410`)을 반환한 단말의 DB `PushSubscription.active`를 `false`로 자동 비활성화함을 검증함.
   - `POST .../snooze` (`10분`) 요청 후 재알림 도래 시 `INTAKE_SNOOZE_REMINDER` 발송 및 `DELETE /api/v1/notifications/subscriptions` 구독 해제·멱등성(`200 OK`)을 검증함.
2. **유예 시간(`missedThresholdMinutes`) 경과 시 `MISSED` 자동 전환 및 보호자 케어 알림 필터링 E2E 검증 (`NotificationSchedulerStatisticsIntegrationTest.missedTransitionAfterThresholdAndCaregiverAlertFiltering`)**:
   - 소유자(`OWNER`), 수신 동의 보호자(`CAREGIVER_EDITOR`, `receiveMissedAlert = true`), 수신 거부 보호자(`VIEWER`, `receiveMissedAlert = false`), 공유 회수된 보호자(`REVOKED`), 비인가 제3자 계정을 구성하고 각각 Push 구독을 등록함.
   - 유예 시간(`30분`) 경과 직전(`now == deadline`) 실행 시 `0건` 전환, 경과 직후(`now > deadline`) 실행 시 미체크 `PENDING` 로그만 `MISSED`로 전환되고 이미 `TAKEN` 처리된 로그는 유지됨을 확인함.
   - 미복용 케어 알림(`CAREGIVER_MISSED_ALERT`)이 **오직 `ACCEPTED` 상태이면서 `receiveMissedAlert = true`인 보호자에게만** 발송되고, 수신 거부·공유 회수·소유자·제3자에게는 발송되지 않음을 검증함.
3. **월간 복약 캘린더·기간별 복약 순응도 통계 정합성 및 RBAC 접근 제어 검증 (`NotificationSchedulerStatisticsIntegrationTest.monthlyCalendarAndAdherenceStatisticsAccuracyWithRbac`)**:
   - 월간 3개 일자에 걸쳐 2개 약물의 `TAKEN`, `MISSED`, `SKIPPED`, `PENDING` 로그를 구성하고 `GET /api/v1/profiles/{profileId}/intake-logs/calendar`의 전체 일수(`YearMonth.lengthOfMonth()`) 및 배지(`ALL_TAKEN`, `HAS_MISSED`, `PARTIAL`, `NONE`), 일자별 달성률 정합성을 검증함.
   - `GET /api/v1/profiles/{profileId}/statistics/adherence`의 전체 순응도(`3/6 = 50.0%`) 및 약물별 순응도(`66.7%`, `33.3%`) 정합성과 `VIEWER` 조회 허용(`200 OK`), 제3자 차단(`403 FORBIDDEN`)을 검증함.

### 검증 기록
- **검증 시점**: 2026-11-13
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (`@SpringBootTest`, `@AutoConfigureMockMvc`, H2 PostgreSQL Mode, Virtual Threads, `@MockitoBean`)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  $env:SPRING_PROFILES_ACTIVE = "test"
  .\gradlew.bat test check --no-daemon --rerun-tasks
  ```
- **실제 결과**: `BUILD SUCCESSFUL in 23s` (전체 38개 테스트 클래스, 151개 테스트 케이스 중 통과 151, 실패 0, 건너뜀 0, 오류 0)
  - `NotificationSchedulerStatisticsIntegrationTest` (신규 통합 테스트 3건 전원 통과)
  - Phase 01~04 기존 단위·슬라이스·통합 테스트 148건 회귀 검증 전원 통과
- **증거 경로**:
  - 통합 테스트 코드: `src/test/java/com/phillog/domain/notification/NotificationSchedulerStatisticsIntegrationTest.java`
  - 테스트 리포트: `build/reports/tests/test/index.html`, `build/test-results/test/TEST-com.phillog.domain.notification.NotificationSchedulerStatisticsIntegrationTest.xml`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: Web Push 구독 등록/Upsert/해제, Virtual Threads 비동기 발송 및 `GONE` 만료 구독 비활성화, 자정 선생성·정시/Snooze 알림·`MISSED` 자동 전환 및 보호자 케어 알림 필터링, 월간 캘린더·순응도 통계 정합성 및 Phase 01~04 전체 회귀 테스트 완료.
  - 미실행 사항: `SchedulingConfig`(`@Profile("!test")`) 실 운영 cron 트리거 및 실제 Redis/PostgreSQL/VAPID 외부 Push 서버 연동은 로컬 테스트 프로파일에서 `@MockitoBean`/`Mock`으로 대체 검증됨.


---

## [x] `TASK-P04-PM-01` 전체 Phase(01~04) 완료 산출물 종합 검수 및 `FEATURES.md` 릴리스 반영

- **우선순위**: P1
- **Phase**: 04
- **담당**: PM
- **선행 조건**: `TASK-P04-QA-01` (완료)
- **완료일**: 2026-11-13
- **목표**: Phase 01~04의 모든 완료 작업 보관 원문과 검증 범위를 최종 검수하고, [FEATURES.md](../FEATURES.md)에 구현·검증 완료된 사용자 기능 카탈로그 및 변경 이력을 최신화한다.
- **완료 기준(DoD)**:
  - [x] `archive/TASKS_PHASE_01.md` ~ `TASKS_PHASE_04.md` 원문 누락·증거 링크·최근 완료 요약 5개 제한 준수 여부 검수 완료
  - [x] `FEATURES.md`의 기능 카탈로그에 전체 도메인 엔드포인트·주요 파일·검증 상태 반영 완료
  - [x] 문서 간 링크 및 UTF-8 인코딩 검증 완료

### 진행 결과 및 판단 이력
1. **아카이브 원문 및 일감 전수 검수**:
   - `archive/TASKS_PHASE_01.md` (4건), `TASKS_PHASE_02.md` (6건), `TASKS_PHASE_03.md` (5건), `TASKS_PHASE_04.md` (5건, 본 작업 포함) 총 20개 일감이 모두 `[x]` 완료 상태로 누락 없이 보관됨을 확인함.
   - `TASKS.md`의 `Recent Completions` 5개 제한 규칙에 따라 `TASK-P04-PM-01` 요약을 최상단에 등록하고, 가장 오래된 `TASK-P03-QA-01` 요약은 `TASKS.md`에서 제거함(원문은 `archive/TASKS_PHASE_03.md`에 보존됨).
2. **`FEATURES.md` 및 `README.md` 정합성 검수·갱신**:
   - `FEATURES.md` 기능 카탈로그에 등록된 15개 기능 그룹 및 43개 주요 Java 파일이 `src/main/java/com/phillog` 내 실제 파일과 100% 일치하고, `API_SPEC.md`의 전체 엔드포인트가 누락 없이 반영됨을 확인함.
   - `FEATURES.md` 변경 이력에 `TASK-P04-PM-01` 최종 검수 및 백엔드 MVP(`v1.0.0`) 릴리스 마감 내역을 추가하고, `README.md`의 Phase 01~04 로드맵 상태를 완료 상태로 최신화함.

### 검증 기록
- **검증 시점**: 2026-11-13
- **검증 방법**: Python 자동화 검증 스크립트를 통해 20개 Task ID 전수 존재 여부, `TASKS.md` Backlog 0건 및 `Recent Completions` 5건 유지 여부, `FEATURES.md` 내 Java 파일 실존 여부, 마크다운 상대 경로 링크 해석 및 UTF-8 인코딩을 점검함.
- **검증 범위 및 미실행 사항**:
  - 검증 범위: 거버넌스·기획·릴리스 문서 전체 정합성, 파일/링크 유효성, UTF-8 인코딩 검증 완료.
  - 미실행 사항: 제품 소스 코드 및 테스트 실행은 선행 `TASK-P04-QA-01`에서 38개 클래스 151개 케이스 100% 통과로 검증 완료되었으며, 본 문서 작업에서는 재빌드하지 않음.
