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
