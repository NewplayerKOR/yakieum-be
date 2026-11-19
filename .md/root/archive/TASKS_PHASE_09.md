# TASKS_PHASE_09.md - Phase 09 완료 작업 원문 보관

- **대상 Phase**: Phase 09 (가족 돌봄·알림 인프라 고도화 & 통합 대시보드: F6 인앱 알림 이력함, F7 가족 전체 오늘 대시보드, F8 방해 금지 시간·알림 세부 설정)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P09-PM-01` Phase 09~12 확장 마스터 로드맵 확정, Phase 09 `SRS.md`/`API_SPEC.md` v1.5.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 09
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**:
    1. F1~F12 전체 확장 기능을 의존성·외부 연동 여부에 따라 4개 Phase(`Phase 09: F6·F7·F8`, `Phase 10: F1·F2·F3`, `Phase 11: F4·F10·F12`, `Phase 12: F9·F11·F5`)로 분할한 마스터 로드맵을 확정하고 `README.md`에 반영한다.
    2. Phase 09(`F6` 인앱 알림 이력함, `F7` 가족 전체 오늘 복약 대시보드, `F8` 방해 금지 시간 및 알림 세부 수신 설정)의 데이터 모델·비즈니스 규칙·REST API 계약을 `SRS.md` v1.5.0 및 `API_SPEC.md` v1.5.0(48개 엔드포인트, 26개 표준 `ErrorCode`)에 확정 반영한다.
    3. `TASKS.md`에 Phase 09 실행 WBS(`TASK-P09-DEV-01`, `TASK-P09-DEV-02`, `TASK-P09-QA-01`, `TASK-P09-PM-02`)를 등록하고 `front/.md/docs/*` 전달 문서 3종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`)을 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v1.5.0에 `User` 방해 금지/세부 수신 설정(`@ColumnDefault` `ddl-auto: update` 호환), `NotificationLog` 엔티티·방해 금지 기록 보존 정책·30일 정리 스케줄러·회원탈퇴 FK 정리 연동 및 `GET /api/v1/dashboard/today` 집계 규칙(`5.11`절)이 명시된다.
    - `API_SPEC.md` v1.5.0에 신규 6개 엔드포인트(`10.5`~`10.9`, `11.1`) 및 신규 에러 코드 `NOTIFICATION_NOT_FOUND`(총 48개 API, 26개 `ErrorCode`)가 반영된다.
    - `TASKS.md` Backlog에 Phase 09 DEV/QA/PM 작업 4건이 등록되고 `Recent Completions` 최대 5건 규칙이 유지된다.
    - `front/.md/docs/*` 3종이 최신 계약과 동기화되고, 모든 문서가 UTF-8(No BOM)·CJK/치환문자 0건·링크 정합성 기준을 통과한다.
  - **실제 결과**:
    - `back/.md/docs/SRS.md` v1.5.0 개정(ERD 및 `5.11`절 추가), `back/.md/docs/API_SPEC.md` v1.5.0 개정(48개 엔드포인트, 26개 `ErrorCode`), `back/README.md` Phase 09~12 로드맵 반영 완료.
    - `back/.md/root/TASKS.md` Phase 09 WBS 4건 등록, `archive/TASKS_PHASE_09.md` 원문 보관 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 동기화 완료.
  - **검증 범위 및 증거**:
    - PowerShell 자동 검증으로 수정 문서 전체 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `Recent Completions = 5`·제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음 (Phase 09 구현·테스트는 `TASK-P09-DEV-01`~`DEV-02` 및 `TASK-P09-QA-01`에서 수행).


- [x] `TASK-P09-DEV-01` 알림 세부 수신 설정·방해 금지 시간(`F8`) 및 인앱 알림 이력함(`F6`: `NotificationLog` 저장·조회·읽음·30일 정리 스케줄러·회원탈퇴 연동) 구현
  - **Phase**: Phase 09
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19 (GitHub Issue #23)
  - **목표**: `SRS.md` v1.5.0(`5.11` 1~2절) 및 `API_SPEC.md` v1.5.0(`10.5`~`10.9`) 계약에 따라 사용자 알림 세부 설정·방해 금지 시간 및 인앱 알림 이력함을 구현한다.
  - **완료 기준 (DoD)**:
    - 단위/컨트롤러/서비스/통합 테스트(자정 경계 방해 금지, 유형별 토글, 인앱 이력 저장/페이징/읽음/타인 차단 `404`, 30일 정리 스케줄러, 회원탈퇴 시 `notification_logs` 정리 포함) 작성 및 `./gradlew test check` 100% 통과.
  - **실제 결과**:
    - `ErrorCode`에 `NOTIFICATION_NOT_FOUND` (`404 Not Found`)를 추가하여 표준 에러 코드 26종을 완성함.
    - `User` 엔티티에 `quietHoursEnabled`, `quietStartTime`, `quietEndTime`, `receiveIntakeReminder`, `receiveMissedAlert`, `receiveCaregiverTakenAlert`, `receiveLowStockAlert` 컬럼(`@ColumnDefault` 포함 `ddl-auto: update` 무중단 호환)과 `updateNotificationPreferences`, `isNotificationTypeEnabled`, `isInQuietHours` 도메인 메서드를 추가하고 `GET`/`PATCH /api/v1/notifications/preferences`를 구현함.
    - `NotificationType`, `NotificationLog`(`notification_logs`, 인덱스 3종), `NotificationLogRepository`, `NotificationPreferenceService`, `NotificationHistoryService`, DTO 6종 및 `GET /api/v1/notifications`, `PATCH /api/v1/notifications/{notificationId}/read`, `PATCH /api/v1/notifications/read-all` 엔드포인트를 구현함.
    - `WebPushNotificationService` 및 `IntakeNotificationBatchService`에 알림 유형 토글 차단(`false` 시 Web Push·인앱 모두 미발송), `User.timezone` 기반 방해 금지 시간(자정 경계·주간 구간) Web Push 억제 + 인앱 이력 적재 정책을 연동하고, `IntakeReminderScheduler`에 매일 `03:00 KST` Redis 분산 락 기반 30일 경과 `notification_logs` 정리 스케줄러 및 `UserService.withdrawMe()` 연쇄 삭제를 추가함.
  - **검증 범위 및 증거**:
    - `NotificationPreferenceAndHistoryServiceTest`, `Phase09NotificationPreferenceHistoryIntegrationTest` 신설 및 `GlobalExceptionHandlerTest`, `WebPushNotificationServiceTest`, `IntakeNotificationBatchServiceTest`, `NotificationControllerTest`, `UserServiceTest`, 기존 통합 테스트 7종 보강.
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 48개 테스트 클래스 / 241개 테스트 케이스 100% 통과(통과 241, 실패 0, 오류 0, 건너뜀 0) 및 수정/신규 파일 UTF-8 무결성(U+FFFD 0건, CJK 0건) 검증 완료.
  - **미실행 사항**: 없음 (실 PostgreSQL 18 `ddl-auto: update` 및 통합 E2E QA는 `TASK-P09-QA-01`에서 수행).


- [x] `TASK-P09-DEV-02` 가족 전체 오늘 복약 대시보드 통합 API(`F7`: `GET /api/v1/dashboard/today`) 구현
  - **Phase**: Phase 09
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19 (GitHub Issue #25)
  - **목표**: `SRS.md` v1.5.0(`5.11` 3절) 및 `API_SPEC.md` v1.5.0(`11.1`) 계약에 따라 인증 사용자의 소유·공유 전체 프로필 오늘 복약 현황을 단일 API로 집계 반환한다.
  - **완료 기준 (DoD)**:
    - 소유+공유 다중 프로필 대시보드 집계, 정렬 순서, On-Demand 보정, 미수락/회수 프로필 제외, `unreadNotificationCount` 정합성 테스트 작성 및 `./gradlew test check` 100% 통과.
  - **실제 결과**:
    - N+1 쿼리를 차단하기 위해 `IntakeLogRepository.findAllWithProfileAndScheduleByProfileIdInAndScheduledDate`, `IntakeScheduleRepository.findAllActiveWithProfileAndMedicationByProfileIdIn`, `MedicationRepository.countLowStockActiveMedicationsByProfileIds` 일괄 조회 쿼리를 추가함.
    - `DashboardProfileSummaryResponse`, `DashboardTodayResponse`, `DashboardService`, `DashboardController`(`GET /api/v1/dashboard/today?date=YYYY-MM-DD`, `date` 생략 시 `User.timezone` 기준 오늘)를 구현함.
    - 소유(`OWNER`) 및 공유 수락(`ACCEPTED`) 프로필을 `SELF` 소유 우선 → 기타 소유 `id` 오름차순 → 공유 `profile.id` 오름차순으로 정렬(`PENDING`/`REVOKED` 제외)하고, 당일/미래 요청에 한해 일괄 On-Demand `IntakeLog` 보정 후 상태별 건수·`adherenceRate`·`nextPendingTime`(`PENDING`/`SNOOZED` 중 최소 예정 시각)·`lowStockMedicationCount`(잔여 3회분 이하 활성 약물 수) 및 최상위 합산(`totalProfiles`, `totalPendingCount`, `totalMissedCount`, `unreadNotificationCount`)을 반환하도록 완료함.
  - **검증 범위 및 증거**:
    - `DashboardServiceTest`, `DashboardControllerTest`, `Phase09DashboardIntegrationTest` 신설.
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 51개 테스트 클래스 / 249개 테스트 케이스 100% 통과(통과 249, 실패 0, 오류 0, 건너뜀 0) 및 수정/신규 파일 UTF-8 무결성(U+FFFD 0건, CJK 0건) 검증 완료.
  - **미실행 사항**: 없음 (통합 E2E QA 및 `FEATURES.md` 갱신은 `TASK-P09-QA-01`에서 수행).



- [x] `TASK-P09-DEV-03` 의약품 동기화(`DrugService`) 트랜잭션 분리·책임 분해, SWR 동시성 제어 및 공용 `JsonMapper` 빈 통일
  - **Phase**: Phase 09
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19 (GitHub Issue #27)
  - **목표**: `DrugService`(1,397줄)의 외부 식약처 OpenAPI 호출 구간과 DB 트랜잭션을 분리해 `HikariCP` 커넥션 장기 점유를 해소하고, SWR 백그라운드 가상 스레드의 생명주기·동시성 제어 및 서비스 구조 분리를 완료한다.
  - **완료 기준 (DoD)**:
    - 외부 API 호출 중 DB 트랜잭션 미점유·SWR 동시성 상한 검증 테스트 추가, 기존 `DrugServiceTest`·`Phase05~07` 통합 테스트 포함 `./gradlew test check` 100% 통과.
  - **실제 결과**:
    - `DrugSwrProperties`, `DrugConfig`(`drugSwrExecutor` 가상 스레드 빈 및 `@PreDestroy` 20초 유한 Graceful Shutdown) 및 `application.yaml`의 `phillog.drug.swr` 설정을 추가함.
    - `DrugService`(1,397줄)를 4개 클래스로 책임 분해함: `DrugSearchCacheService`(Redis 6h 검색 캐시 + Spring 공용 `JsonMapper` 빈 주입), `DrugSyncOrchestrator`(Tier 1~3 외부 병렬 I/O 및 `Semaphore` 기반 SWR 동시성 상한 제어, 트랜잭션 없음), `DrugCachePersistenceService`(짧은 `@Transactional` DB 조회·Upsert 전담), 경량 파사드 `DrugService`(기존 public API 100% 유지, 트랜잭션 없음).
    - `MedicationService.createMedication`, `checkDurSafety`에 `@Transactional(propagation = Propagation.NOT_SUPPORTED)`를 적용하여 약물 등록·DUR 사전 점검 경로에서도 외부 식약처 API 호출 중 DB 트랜잭션이 점유되지 않도록 보장함.
  - **검증 범위 및 증거**:
    - `DrugSearchCacheServiceTest`, `DrugSyncOrchestratorTest`, `Phase09DrugTransactionSwrIntegrationTest` 신설 및 `DrugServiceTest` 갱신.
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 54개 테스트 클래스 / 258개 테스트 케이스 100% 통과(통과 258, 실패 0, 오류 0, 건너뜀 0) 및 수정/신규 파일 UTF-8 무결성(U+FFFD 0건, CJK 0건) 검증 완료.
  - **미실행 사항**: 없음.


- [x] `TASK-P09-DEV-04` 트랜잭션 커밋 후(`AFTER_COMMIT`) 외부 사이드이펙트 분리, 자정 배치 N+1 제거 및 DB 인덱스 최적화
  - **Phase**: Phase 09
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19 (GitHub Issue #29)
  - **목표**: DB 롤백 시 Web Push 오발송 및 Redis Refresh Token 선삭제 불일치를 차단하고, 만료 구독 Self-Invocation 비활성화·자정 배치 N+1 쿼리·회원탈퇴/검색 폴백 인덱스를 최적화한다.
  - **완료 기준 (DoD)**:
    - 트랜잭션 롤백 시 Web Push 미발송·커밋 시 발송 검증, 만료 구독 벌크 `UPDATE` 검증, 자정 배치 쿼리 최적화 검증 테스트 추가 및 `./gradlew test check` 100% 통과.
  - **실제 결과**:
    - `WebPushDispatchEvent`·`WebPushEventListener`, `RefreshTokenRevokeEvent`·`RefreshTokenEventListener`(`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`)를 신설하고 `IntakeLogService`·`IntakeNotificationBatchService`·`UserService`의 외부 Web Push 발송 및 Redis Refresh Token 삭제를 트랜잭션 커밋 이후 실행으로 전환함. `NotificationHistoryService.recordNotifications`에 `Propagation.REQUIRES_NEW`를 적용해 `AFTER_COMMIT` 리스너에서도 인앱 알림 이력이 독립 트랜잭션으로 안전하게 커밋되도록 보장함.
    - `WebPushNotificationService` 내부의 `@Transactional` Self-Invocation을 제거하고 `PushSubscriptionService.deactivateSubscriptionsByIds`(`Propagation.REQUIRES_NEW`) + `PushSubscriptionRepository.deactivateByIdIn`(`@Modifying(flushAutomatically = true, clearAutomatically = true)` 벌크 `UPDATE`)으로 전환함.
    - `IntakeLogRepository.findExistingScheduleDateKeysByScheduledDateIn` 단일 배치 조회 쿼리를 추가하고 `IntakeNotificationBatchService.materializeDailyIntakeLogs`를 다중 타임존 대응 단일 `SELECT` + 메모리 `Set` 필터링으로 전환하여 N+1 `existsBy` 호출을 제거함. `application.yaml`(기본 및 `test` 프로파일)에 `hibernate.jdbc.batch_size: 50`, `order_inserts: true`, `order_updates: true`를 반영함.
    - `IntakeLog`(`intake_logs`)에 `idx_intake_logs_checked_by_user_id` 인덱스를 추가하고, `drug_caches.item_name` 부분 문자열 폴백 검색용 PostgreSQL `pg_trgm` GIN 인덱스 멱등 SQL 스크립트(`src/main/resources/db/postgres/drug_caches_pg_trgm_index.sql`) 및 `DrugCache` Javadoc 운영 가이드를 반영함.
  - **검증 범위 및 증거**:
    - `Phase09AfterCommitAndBatchOptimizationIntegrationTest` 신설 및 `IntakeLogServiceTest`, `IntakeNotificationBatchServiceTest`, `UserServiceTest`, `WebPushNotificationServiceTest` 갱신.
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 55개 테스트 클래스 / 263개 테스트 케이스 100% 통과(통과 263, 실패 0, 오류 0, 건너뜀 0) 및 수정/신규 파일 전체 UTF-8 무결성(U+FFFD 0건, CJK 0건) 검증 완료.
  - **미실행 사항**: 없음 (`drug_caches_pg_trgm_index.sql` 실 PostgreSQL 18 적용 및 Flyway 편입은 `TASK-P09-QA-01`/`QA-02`에서 연계 수행).


- [x] `TASK-P09-DEV-05` 보안·인증 고도화 — 환경변수 기반 CORS 설정, 비밀번호 변경/로그아웃 Access Token 즉시 무효화 및 핵심 API Rate Limiting
  - **Phase**: Phase 09
  - **담당**: DEV
  - **우선순위**: P2
  - **완료일**: 2026-11-19 (GitHub Issue #31)
  - **목표**: 운영 분리 배포 환경의 CORS·인증 세션 보안을 강화하고, 인증 및 외부 API 연동 의약품 검색 엔드포인트의 과도한 트래픽 남용을 차단한다.
  - **완료 기준 (DoD)**:
    - CORS 프리플라이트(`OPTIONS`)·`Access-Control-Allow-Credentials` 검증, 비밀번호 변경·로그아웃 직후 구 Access Token `401` 차단 검증, Rate Limit 초과 `429` 응답 테스트 작성 및 `./gradlew test check` 100% 통과.
  - **실제 결과**:
    - `CorsProperties` 및 `SecurityConfig`에 `CORS_ALLOWED_ORIGINS` 환경변수 기반 `CorsConfigurationSource`(`allowCredentials = true`, 허용 메서드·헤더·노출 헤더 명시, `OPTIONS /**` `permitAll`)를 등록하고 `application.yaml`·`.env.example`을 갱신함.
    - `JwtTokenProvider`에 단조 증가 밀리초 발급 클레임(`iat_ms`) 및 `getIssuedAtEpochMillis`를 추가하고, `TokenRevocationProperties`·`TokenRevocationService`(`user:token-valid-after:{userId}`, Access Token TTL 보관, Redis 장애 시 Fail-Open 기본·`TOKEN_REVOCATION_FAIL_OPEN` 전환 가능)를 신설하여 `JwtAuthenticationFilter`, `AuthService.logout`, `RefreshTokenEventListener`(`AFTER_COMMIT`: 비밀번호 변경·회원탈퇴)와 연동함. `prod` 프로파일 기본 Access Token 만료 시간을 30분(`1800000`ms)으로 단축함.
    - `RateLimitProperties`, `RedisRateLimiter`(고정 윈도우 `INCR`+`EXPIRE`, Fail-Open), `RateLimitFilter` 및 `ApiResponse.error(String, String)`을 구현하여 `POST /api/v1/auth/login`(IP별), `POST /api/v1/auth/signup`(IP별), `GET /api/v1/drugs/search`(인증 계정 `userId`별) 한도 초과 시 HTTP `429 Too Many Requests` + `Retry-After`·`X-RateLimit-*` 헤더 및 표준 JSON(`code: COMMON_TOO_MANY_REQUESTS`, 기존 `ErrorCode` 26종 계약 보존)을 반환하도록 완료함.
  - **검증 범위 및 증거**:
    - `TokenRevocationServiceTest`, `RedisRateLimiterTest`, `Phase09SecurityHardeningIntegrationTest` 신설 및 `AuthServiceTest` 갱신.
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 58개 테스트 클래스 / 272개 테스트 케이스 100% 통과(통과 272, 실패 0, 오류 0, 건너뜀 0) 및 수정/신규 파일 전체 UTF-8 무결성(U+FFFD 0건, CJK 0건) 검증 완료.
  - **미실행 사항**: 없음.


- [x] `TASK-P09-QA-01` Phase 09 방해 금지 시간·인앱 알림 이력함·가족 전체 오늘 대시보드 통합 E2E QA 검증
  - **Phase**: Phase 09
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `TASK-P09-DEV-01`~`DEV-05` 구현물을 `SRS.md` v1.5.0 및 `API_SPEC.md` v1.5.0 계약과 대조하고 전체 회귀 및 실 DB(`ddl-auto: update`) 호환성을 검증한다.
  - **주요 검증 항목**:
    1. `GET`/`PATCH /api/v1/notifications/preferences` 자정 경계(`22:00`~`07:00`)·주간 구간(`13:00`~`15:00`)·경계 시각(`start` 포함/`end` 미포함)·비-KST 타임존(`America/New_York`) 방해 금지 시간 판정, Web Push 억제 + 인앱 `NotificationLog` 보존, `pushEnabled=false` 전면 차단 및 유형별 토글(`ProfileShare.receiveMissedAlert` AND 조건 포함) 검증.
    2. `GET /api/v1/notifications`(`unreadOnly`, `size` 최대 50 상한 클램핑), `PATCH .../read`(타인/미존재 `404 NOTIFICATION_NOT_FOUND`, 기 읽음 멱등 `200`), `PATCH .../read-all`(타인 알림 미영향), 30일 경과 정리 로직 및 `DELETE /api/v1/users/me` 회원탈퇴 시 `notification_logs` FK 안전 삭제·타인 알림 보존 검증.
    3. `GET /api/v1/dashboard/today` 다중 프로필(소유+`CAREGIVER_EDITOR`+`VIEWER`, 미수락/회수 제외) 정렬·집계·과거/당일 On-Demand 경계·`nextPendingTime`·`lowStockMedicationCount`·`unreadNotificationCount` 실시간 연동 E2E 검증.
    4. `./gradlew clean test check` 전체 회귀 통과 및 로컬 PostgreSQL 18 `ddl-auto: update`·`drug_caches_pg_trgm_index.sql`·Redis 연동 무손실 기동·스모크 검증 후 `FEATURES.md` 갱신.
  - **실제 결과**:
    - 독립 QA 통합 테스트 `src/test/java/com/phillog/domain/notification/Phase09QaEndToEndVerificationTest.java`(QA-1~QA-3, 3개 교차 E2E 시나리오) 신설.
    - 제품 코드(`src/main/java`) 변경 0건 상태에서 `.\gradlew.bat clean test check --no-daemon` 전체 59개 테스트 클래스 / 275개 테스트 케이스 100% 통과 확인.
    - 로컬 PostgreSQL 18 + Redis 컨테이너 대상 실서버(`--server.port=18080`, `local` 프로파일, `ddl-auto: update`) 무손실 기동 및 라이브 스모크 통과: `users` 신규 7개 컬럼·`notification_logs` 테이블 및 인덱스 3종·`idx_intake_logs_checked_by_user_id` 확인, `drug_caches_pg_trgm_index.sql` 멱등 적용 및 GIN 인덱스 2종 확인, 알림 설정·`CAREGIVER_TAKEN_ALERT`·대시보드·단건/일괄 읽음·CORS preflight(`http://localhost:3000`)·회원탈퇴 FK 삭제 및 구 Access Token 즉시 `401` 차단 확인 완료.
    - `.md/root/FEATURES.md`, `.md/root/TASKS.md`, `.md/root/archive/TASKS_PHASE_09.md` 최신 상태 반영 완료.
  - **검증 범위 및 증거**:
    - Gradle 전체 회귀: `.\gradlew.bat clean test check --no-daemon` -> `BUILD SUCCESSFUL in 44s`, JUnit XML 집계 `classes=59 tests=275 failures=0 errors=0 skipped=0`.
    - 실 DB/Redis 스모크: `p09_live_smoke.ps1` -> `ALL PHASE 09 LIVE SMOKE CHECKS PASSED!` (exit code `0`, 임시 테스트 데이터 정리 및 `:18080` 포트 해제 확인).
    - 제품 코드 무변경 확인(`git diff ce7704b -- src/main/java` 0건) 및 수정 문서 UTF-8/CJK=0/FFFD=0 검증 완료.
  - **미실행 사항**: 없음 (`TASK-P09-PM-02` 최종 검수 및 `TASK-P09-QA-02`~`QA-03` 후속 인프라 작업 진행 가능).


- [x] `TASK-P09-QA-02` 운영 DB 마이그레이션(Flyway) 도입 및 Spring Boot Actuator · Micrometer 관측성 구축
  - **Phase**: Phase 09
  - **담당**: QA / DevOps
  - **우선순위**: P2
  - **완료일**: 2026-11-19
  - **목표**: `prod` 프로파일의 `ddl-auto: validate` 운영 배포를 안전하게 자동화하고, DB/Redis 헬스체크 및 핵심 성능 메트릭 관측 체계를 구축한다.
  - **주요 구현 항목**:
    1. `spring-boot-starter-flyway` + `flyway-database-postgresql` 도입 및 기준 스키마 마이그레이션 스크립트(`src/main/resources/db/migration/V1__init.sql`, `V2__add_drug_caches_pg_trgm_index.sql`, `baseline-on-migrate: true`, `baseline-version: 1`) 작성.
    2. `spring-boot-starter-actuator` + `micrometer-registry-prometheus` 추가, `ActuatorSecurityProperties`·`SecurityConfig` 기반 `/actuator/health`(liveness/readiness 포함) 프로브 허용 및 `/actuator/metrics`·`/actuator/prometheus` 내부망 CIDR(`ACTUATOR_ALLOWED_CIDRS`) 전용 보안 경계 적용.
    3. `HikariCP` 커넥션 풀(`hikaricp.connections.*`), 식약처 OpenAPI 응답 지연(`phillog.mfds.api.duration`) 및 SWR 메트릭(`phillog.drug.swr.requests`, `phillog.drug.swr.inflight`, `phillog.drug.swr.permits.available`) 계측·노출 및 `.env.example`·`README.md` 운영 가이드 반영.
  - **실제 결과**:
    - `build.gradle.kts`, `application.yaml`, `src/test/resources/application.yaml`, `.env.example`, `README.md` 갱신.
    - `src/main/resources/db/migration/V1__init.sql`, `V2__add_drug_caches_pg_trgm_index.sql` 작성.
    - `ActuatorSecurityProperties.java` 신설, `SecurityConfig.java` 내부망 전용 Actuator 보안 경계 적용, `DrugSyncOrchestrator.java` Micrometer 계측 추가(기존 9-인자 생성자 하위 호환 유지).
    - `Phase09FlywayAndActuatorIntegrationTest.java` 신설.
  - **검증 범위 및 증거**:
    - Gradle 전체 회귀 및 빌드: `.\gradlew.bat clean test check bootJar --no-daemon` -> `BUILD SUCCESSFUL in 39s`, JUnit XML 집계 `classes=60 tests=279 failures=0 errors=0 skipped=0`.
    - 실 PostgreSQL 18 + Redis 라이브 검증(`p09_qa02_live_smoke.ps1`, `prod` 프로파일 `ddl-auto: validate`):
      - 신규 빈 DB(`phillog_flyway_verify` 생성→검증→삭제): `flyway_schema_history: 1:SQL:true, 2:SQL:true`, `/actuator/health UP (db=UP, redis=UP)`, `/actuator/metrics`(HikariCP·SWR) & `/actuator/prometheus` 200 OK.
      - 기존 `phillog` DB: `flyway_schema_history: 1:BASELINE:true, 2:SQL:true`, `/actuator/health UP (db=UP, redis=UP)`, `/actuator/metrics` & `/actuator/prometheus` 200 OK, `:18080` 포트 해제 확인.
  - **미실행 사항**: 없음.


- [x] `TASK-P09-QA-03` 프로덕션 멀티스테이지 `Dockerfile` 구축 및 GitHub Actions CI 커버리지(JaCoCo)·정적 분석 고도화
  - **Phase**: Phase 09
  - **담당**: QA / DevOps
  - **우선순위**: P2
  - **완료일**: 2026-11-19
  - **목표**: 백엔드 애플리케이션의 경량·보안 컨테이너 배포 기반을 마련하고, CI 파이프라인에 테스트 커버리지 및 정적 분석 품질 게이트를 추가한다.
  - **주요 구현 항목**:
    1. 백엔드 멀티스테이지 `Dockerfile`(JDK 25 빌드 → JRE 25 non-root `app` 실행, `HEALTHCHECK`, `MaxRAMPercentage=75.0`·`SIGTERM` Graceful Shutdown 옵션 반영) 및 `.dockerignore` 작성.
    2. `build.gradle.kts`에 JaCoCo(`0.8.14`, XML/HTML 리포트) 및 Checkstyle(`10.26.1`, `config/checkstyle/checkstyle.xml`) 추가, `.github/workflows/ci.yml`에 `./gradlew clean check jacocoTestReport --no-daemon`, 품질 리포트 아티팩트 업로드 및 `docker-build-verify` 잡 추가.
  - **실제 결과**:
    - `Dockerfile`, `.dockerignore`, `config/checkstyle/checkstyle.xml` 신설 및 `build.gradle.kts`, `.github/workflows/ci.yml` 갱신.
    - Checkstyle 도입 시 검출된 미사용 import 8건(`MedicationService.java` 1건, 테스트 7건) 제거 및 `DrugSyncOrchestratorTest` 비동기 검증 레이스 컨디션 보완.
  - **검증 범위 및 증거**:
    - Gradle 품질 게이트: `.\gradlew.bat clean check jacocoTestReport --no-daemon` -> `BUILD SUCCESSFUL in 45s`, Checkstyle Main/Test 위반 0건, 전체 60개 테스트 클래스 / 279개 테스트 케이스 100% 통과, JaCoCo 커버리지(`INSTRUCTION 92.81%`, `LINE 91.93%`, `BRANCH 73.63%`, `METHOD 94.42%`, `CLASS 99.54%`) 확인.
    - Docker 빌드·기동 검증: `docker build --tag phill-log-back:qa03-verify .` 성공, `prod` 프로파일 컨테이너 실행 시 `user=app`(non-root), `GET /api/health` `200 OK`, `GET /actuator/health` `UP (db=UP, redis=UP)` 확인 후 임시 컨테이너/이미지 정리 완료.
  - **미실행 사항**: 없음.


- [x] `TASK-P09-PM-02` Phase 09 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - **Phase**: Phase 09
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `TASK-P09-DEV-01`~`DEV-05` 및 `TASK-P09-QA-01`~`QA-03` 완료 산출물과 명세-구현 정합성(48개 API, 26개 `ErrorCode`, 보안 필터·운영/CI 인프라)을 최종 검수하고, `API_SPEC.md` 구현 완료 상태 현행화·`README.md`/`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*` 최종 동기화를 완료한다.
  - **완료 기준 (DoD)**:
    - `NotificationController`, `DashboardController`, `ErrorCode` 구현이 `SRS.md`/`API_SPEC.md` v1.5.0 계약(48개 API, 26개 `ErrorCode`)과 100% 일치함을 확인한다.
    - `.\gradlew.bat check --no-daemon` 전체 60개 테스트 클래스 / 279개 테스트 케이스 100% 통과 및 Checkstyle 0건을 재확인한다.
    - `API_SPEC.md`, `FEATURES.md`, `README.md`, `TASKS.md`, `TASKS_PHASE_09.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`가 최신 완료 상태로 동기화되고 UTF-8(No BOM)·CJK/치환문자 0건·링크·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `NotificationController.java`, `DashboardController.java`, `ErrorCode.java`(26개) 대조 검수 완료 및 `.\gradlew.bat check --no-daemon` 전체 `60개 클래스 / 279개 테스트` 통과·Checkstyle 0건 재확인 완료.
    - `API_SPEC.md` v1.5.0 구현 완료 상태 및 Phase 09 보안 필터 안내(CORS·Access Token 즉시 무효화·`429` Rate Limiting) 반영, `FEATURES.md`·`README.md` 릴리스 반영, `TASKS.md` Backlog 종료(`OPEN_BACKLOG = 0`) 및 `front/.md/docs/*` 3종 최종 동기화 완료.
  - **검증 범위 및 증거**:
    - Gradle 품질 게이트 재검증: `.\gradlew.bat check --no-daemon` -> `BUILD SUCCESSFUL`, JUnit XML `CLASSES=60 TESTS=279 FAILURES=0 ERRORS=0 SKIPPED=0`.
    - 문서 무결성 검증: 수정 문서 전체 `BOM_FAIL=0`, `CJK=0`, `BROKEN=0`, 양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치, `TASKS.md` `RECENT=5`, `OPEN_BACKLOG=0`, 제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음.
