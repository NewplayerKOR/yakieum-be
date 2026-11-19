# TASKS.md - Single Source of Tasks

[작성 및 수정 규칙]

- 상태 표기: [ ] 대기 | [-] 진행 중 | [x] 완료 | [!] 블로커/이슈. 상태 변경과 블로커 판단은 AGENTS.md의 공통 기준을 따른다.
- 우선순위: P0 (긴급) > P1 (중요) > P2 (개선/선택). 결함의 영향과 긴급도는 AGENTS.md의 분류 기준으로 판단한다.
- 업무 식별: 작업마다 프로젝트 내 고유 작업 ID·Phase·담당·목표·완료 기준(DoD)을 명시한다. 첫 Phase는 01이며 이후 증가시키고, 작업 ID는 보관 후에도 재사용하지 않는다.
- 검증 및 완료: AGENTS.md의 작업 유형별 검증 기준을 적용하고, DoD·실제 결과·검증 범위·증거·미실행 사항을 확인한 뒤 [x]로 변경한다. 다른 역할의 미완료 작업을 임의로 완료 처리하지 않는다.
- 활성 작업 단일화: 진행·대기·보류 업무는 본 파일에서만 관리한다. 완료 원문 보관과 정정 절차는 AGENTS.md의 작업 라이프사이클을 따른다.
- 최근 완료 요약: 완료 작성자가 원문 보관과 링크 확인을 마친 뒤 요약으로 전환한다. 작업 ID·제목·완료일·핵심 결과·검증 범위·원문 링크를 완료 시각 내림차순으로 최대 5개 유지한다. 초과 요약을 제거해도 보관 원문은 유지한다.
- 보관 위치: 본 파일과 같은 디렉터리의 archive/TASKS_PHASE_01.md 등 해당 Phase 파일에 원문을 보관하고 아래 Phase별 보관 목록에 연결한다. 실제 완료 작업이 없으면 빈 보관 파일이나 링크를 미리 만들지 않는다.
- 문서 구분: FEATURES.md에는 구현·검증된 사용자 기능의 현재 명세를 반영하고, 작업 원문과 상세 이력은 Phase별 보관 파일에 유지한다.

---

## 1. Active Tasks (진행 중인 작업)

(현재 진행 중인 작업 없음)

---

## 2. Backlog (대기 중인 작업)

### [DEV]

- [ ] `TASK-P09-DEV-01` 알림 세부 수신 설정·방해 금지 시간(`F8`) 및 인앱 알림 이력함(`F6`: `NotificationLog` 저장·조회·읽음·30일 정리 스케줄러·회원탈퇴 연동) 구현
  - **Phase**: Phase 09 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.5.0(`5.11` 1~2절) 및 `API_SPEC.md` v1.5.0(`10.5`~`10.9`) 계약에 따라 사용자 알림 세부 설정·방해 금지 시간 및 인앱 알림 이력함을 구현한다.
  - **주요 구현 항목**:
    1. `ErrorCode`에 `NOTIFICATION_NOT_FOUND` (`404 Not Found`) 추가 (총 26개).
    2. `User` 엔티티에 `quietHoursEnabled`, `quietStartTime`, `quietEndTime`, `receiveIntakeReminder`, `receiveMissedAlert`, `receiveCaregiverTakenAlert`, `receiveLowStockAlert` 필드 추가 (`NOT NULL` 컬럼은 `ddl-auto: update` 무중단 호환용 `@ColumnDefault` 필수) 및 `GET`/`PATCH /api/v1/notifications/preferences` 구현 (`quietHoursEnabled = true` 시 시각 누락/동일 시각 `400 COMMON_INVALID_INPUT`).
    3. `NotificationLog` 엔티티(`notification_logs`, 인덱스 포함)·Repository·Service·Controller 구현: `GET /api/v1/notifications` (`unreadOnly`, 페이징, `unreadCount` 포함), `PATCH /api/v1/notifications/{notificationId}/read` (타인/미존재 `404`, 기 읽음 멱등 `200`), `PATCH /api/v1/notifications/read-all` (`updatedCount` 반환).
    4. `WebPushNotificationService` 및 알림 발송 경로 연동: 알림 유형 토글(`false` 시 Web Push·인앱 모두 미발송), `User.timezone` 기준 자정 경계 포함 방해 금지 시간 판정(방해 금지 시간대 Web Push 억제 + 인앱 `NotificationLog` 정상 적재).
    5. 매일 `03:00 KST` Redis 분산 락 기반 30일 경과 `notification_logs` 정리 스케줄러 구현 및 `UserService.withdraw()` 회원탈퇴 연쇄 삭제 목록에 `notification_logs` 추가.
  - **완료 기준 (DoD)**:
    - 단위/컨트롤러/서비스 테스트(자정 경계 방해 금지, 유형별 토글, 인앱 이력 저장/페이징/읽음/타인 차단 `404`, 회원탈퇴 시 `notification_logs` 정리 포함) 작성 및 `./gradlew test check` 100% 통과.

- [ ] `TASK-P09-DEV-02` 가족 전체 오늘 복약 대시보드 통합 API(`F7`: `GET /api/v1/dashboard/today`) 구현
  - **Phase**: Phase 09 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.5.0(`5.11` 3절) 및 `API_SPEC.md` v1.5.0(`11.1`) 계약에 따라 인증 사용자의 소유·공유 전체 프로필 오늘 복약 현황을 단일 API로 집계 반환한다.
  - **주요 구현 항목**:
    1. `GET /api/v1/dashboard/today?date=YYYY-MM-DD` (`date` 생략 시 `User.timezone` 기준 오늘) 컨트롤러·서비스·응답 DTO 구현.
    2. 소유(`OWNER`) 및 공유 수락(`ACCEPTED`) 프로필 일괄 조회(정렬: 본인 `SELF` 소유 우선 → 기타 소유 `id` 오름차순 → 공유 `id` 오름차순), 프로필별 On-Demand 당일 `IntakeLog` 보정, 상태별 건수·`adherenceRate`·`nextPendingTime`·`lowStockMedicationCount` 집계 및 최상위 합산(`totalProfiles`, `totalPendingCount`, `totalMissedCount`, `unreadNotificationCount`) 반환.
    3. `PENDING`/`REVOKED` 공유 프로필 제외 및 N+1 쿼리 최소화.
  - **완료 기준 (DoD)**:
    - 소유+공유 다중 프로필 대시보드 집계, 정렬 순서, On-Demand 보정, 미수락/회수 프로필 제외, `unreadNotificationCount` 정합성 테스트 작성 및 `./gradlew test check` 100% 통과.

- [ ] `TASK-P09-DEV-03` 의약품 동기화(`DrugService`) 트랜잭션 분리·책임 분해, SWR 동시성 제어 및 공용 `JsonMapper` 빈 통일
  - **Phase**: Phase 09 | **담당**: DEV | **우선순위**: P1
  - **목표**: `DrugService`(1,397줄)의 외부 식약처 OpenAPI 호출 구간과 DB 트랜잭션을 분리해 `HikariCP` 커넥션 장기 점유를 해소하고, SWR 백그라운드 가상 스레드의 생명주기·동시성 제어 및 서비스 구조 분리를 완료한다.
  - **주요 구현 항목**:
    1. `DrugService` 책임 분리: Redis 검색 캐시(`DrugSearchCacheService`), Tier 1~3 외부 병렬 동기화·SWR(`DrugSyncOrchestrator`), 짧은 트랜잭션 영속화(`DrugCachePersistenceService`).
    2. `searchDrugs`, `getOrSyncDrugCacheByItemSeq`, `getOrSyncLightweightDrugsByItemSeqs`의 외부 HTTP I/O 구간을 `@Transactional` 밖으로 분리하고 DB 조회·Upsert 구간만 짧은 트랜잭션(`TransactionTemplate` 또는 `DrugCachePersistenceService`)으로 한정.
    3. `triggerBackgroundSwrRefresh`의 비관리 `Thread.ofVirtual().start(...)`를 Spring 관리 `ExecutorService` 빈 + `Semaphore`(동시 SWR 상한 제어)로 전환해 Graceful Shutdown(`20s`) 대기 보장 및 외부 API 폭주 방지.
    4. `DrugService` 내 직접 생성 `JsonMapper.builder().build()`를 Spring 공용 `JsonMapper` 빈 주입으로 통일.
  - **완료 기준 (DoD)**:
    - 외부 API 호출 중 DB 트랜잭션 미점유·SWR 동시성 상한 검증 테스트 추가, 기존 `DrugServiceTest`·`Phase05~07` 통합 테스트 포함 `./gradlew test check` 100% 통과.

- [ ] `TASK-P09-DEV-04` 트랜잭션 커밋 후(`AFTER_COMMIT`) 외부 사이드이펙트 분리, 자정 배치 N+1 제거 및 DB 인덱스 최적화
  - **Phase**: Phase 09 | **담당**: DEV | **우선순위**: P1
  - **목표**: DB 롤백 시 Web Push 오발송 및 Redis 토큰 선삭제 불일치를 차단하고, 만료 구독 Self-Invocation 비활성화·자정 배치 N+1 쿼리·회원탈퇴/검색 폴백 인덱스를 최적화한다.
  - **주요 구현 항목**:
    1. `IntakeLogService`, `IntakeNotificationBatchService`, `UserService`의 비동기 Web Push 발송 및 Redis Refresh Token 삭제를 `ApplicationEventPublisher` + `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` 기반으로 전환.
    2. `WebPushNotificationService.deactivateExpiredSubscriptions`의 내부 Self-Invocation `@Transactional` 무효화를 해소하고 `PushSubscriptionRepository` `@Modifying` 벌크 `UPDATE` 쿼리로 전환.
    3. `IntakeNotificationBatchService.materializeDailyIntakeLogs` 루프 내 `existsByScheduleIdAndScheduledDate` N+1 호출을 대상 일자 `scheduleId` 단일 `SELECT` + 메모리 `Set` 필터링 및 `hibernate.jdbc.batch_size` 배치 저장으로 최적화.
    4. `IntakeLog`(`intake_logs`)에 `checked_by_user_id` 인덱스(`idx_intake_logs_checked_by_user_id`)를 추가하고, `drug_caches.item_name` 폴백 검색용 PostgreSQL `pg_trgm` GIN 인덱스 적용 방안을 반영.
  - **완료 기준 (DoD)**:
    - 트랜잭션 롤백 시 Web Push 미발송·커밋 시 발송 검증, 만료 구독 벌크 `UPDATE` 검증, 자정 배치 쿼리 최적화 검증 테스트 추가 및 `./gradlew test check` 100% 통과.

- [ ] `TASK-P09-DEV-05` 보안·인증 고도화 — 환경변수 기반 CORS 설정, 비밀번호 변경/로그아웃 Access Token 즉시 무효화 및 핵심 API Rate Limiting
  - **Phase**: Phase 09 | **담당**: DEV | **우선순위**: P2
  - **목표**: 운영 분리 배포 환경의 CORS·인증 세션 보안을 강화하고, 인증 및 외부 API 연동 의약품 검색 엔드포인트의 과도한 트래픽 남용을 차단한다.
  - **주요 구현 항목**:
    1. `SecurityConfig`에 `CORS_ALLOWED_ORIGINS` 환경변수 기반 `CorsConfigurationSource` 등록(`allowCredentials = true`, 허용 메서드·헤더 명시) 및 `.env.example` 갱신.
    2. Access Token 만료 시간 단축 검토 및 Redis 기반 `user:token-valid-after:{userId}` 타임스탬프(또는 단기 블랙리스트) 검증을 `JwtAuthenticationFilter`에 추가해 비밀번호 변경·로그아웃·탈퇴 직후 기존 Access Token 즉시 차단(Redis 장애 시 정책 명시).
    3. `/api/v1/auth/login`, `/api/v1/auth/signup`, `/api/v1/drugs/search` 대상 Redis 기반 IP/계정별 Rate Limiting(`429 Too Many Requests`) 적용.
  - **완료 기준 (DoD)**:
    - CORS 프리플라이트(`OPTIONS`)·`Access-Control-Allow-Credentials` 검증, 비밀번호 변경·로그아웃 직후 구 Access Token `401` 차단 검증, Rate Limit 초과 `429` 응답 테스트 작성 및 `./gradlew test check` 100% 통과.

### [QA / DevOps]

- [ ] `TASK-P09-QA-01` Phase 09 방해 금지 시간·인앱 알림 이력함·가족 전체 오늘 대시보드 통합 E2E QA 검증
  - **Phase**: Phase 09 | **담당**: QA / DevOps | **우선순위**: P1
  - **목표**: `TASK-P09-DEV-01`~`DEV-02` 구현물을 `SRS.md` v1.5.0 및 `API_SPEC.md` v1.5.0 계약과 대조하고 전체 회귀 및 실 DB(`ddl-auto: update`) 호환성을 검증한다.
  - **주요 검증 항목**:
    1. `GET`/`PATCH /api/v1/notifications/preferences` 자정 경계(`22:00`~`07:00`)·주간 구간 방해 금지 시간 판정, Web Push 억제 + 인앱 `NotificationLog` 보존, 유형별 토글 차단 검증.
    2. `GET /api/v1/notifications`, `PATCH .../read`(타인 `404`, 기 읽음 멱등 `200`), `PATCH .../read-all`, 30일 경과 정리 로직 및 `DELETE /api/v1/users/me` 회원탈퇴 시 `notification_logs` FK 안전 삭제 검증.
    3. `GET /api/v1/dashboard/today` 다중 프로필(소유+`CAREGIVER_EDITOR`+`VIEWER`, 미수락/회수 제외) 집계·정렬·`nextPendingTime`·`lowStockMedicationCount`·`unreadNotificationCount` E2E 검증.
    4. `./gradlew clean test check` 전체 회귀 통과 및 로컬 PostgreSQL 18 `ddl-auto: update` 무손실 기동·스모크 검증 후 `FEATURES.md` 갱신.

- [ ] `TASK-P09-QA-02` 운영 DB 마이그레이션(Flyway) 도입 및 Spring Boot Actuator · Micrometer 관측성 구축
  - **Phase**: Phase 09 | **담당**: QA / DevOps | **우선순위**: P2
  - **목표**: `prod` 프로파일의 `ddl-auto: validate` 운영 배포를 안전하게 자동화하고, DB/Redis 헬스체크 및 핵심 성능 메트릭 관측 체계를 구축한다.
  - **주요 구현 항목**:
    1. `flyway-core` + `flyway-database-postgresql` 도입 및 기준 스키마 마이그레이션 스크립트(`src/main/resources/db/migration/V1__init.sql` 등, 기존 DB 호환용 `baseline-on-migrate` 설정 포함) 작성.
    2. `spring-boot-starter-actuator` + Micrometer(Prometheus) 추가 및 내부망 전용 `/actuator/health`(PostgreSQL·Redis 상태 점검), `/actuator/metrics`, `/actuator/prometheus` 보안 경계 설정.
    3. `HikariCP` 커넥션 풀·식약처 OpenAPI 응답 지연·SWR 히트율 메트릭 노출 확인 및 `.env.example`·운영 가이드 반영.
  - **완료 기준 (DoD)**:
    - 로컬 PostgreSQL 18 + Redis 환경에서 Flyway 마이그레이션 적용 및 `ddl-auto: validate` 정상 기동, `/actuator/health` DB/Redis 상태 확인 및 `./gradlew clean test check` 100% 통과.

- [ ] `TASK-P09-QA-03` 프로덕션 멀티스테이지 `Dockerfile` 구축 및 GitHub Actions CI 커버리지(JaCoCo)·정적 분석 고도화
  - **Phase**: Phase 09 | **담당**: QA / DevOps | **우선순위**: P2
  - **목표**: 백엔드 애플리케이션의 경량·보안 컨테이너 배포 기반을 마련하고, CI 파이프라인에 테스트 커버리지 및 정적 분석 품질 게이트를 추가한다.
  - **주요 구현 항목**:
    1. 백엔드 멀티스테이지 `Dockerfile`(JDK 25 빌드 → JRE 25 slim/distroless non-root 실행, `HEALTHCHECK`, JVM 메모리·Graceful Shutdown 옵션 반영) 및 `.dockerignore` 작성.
    2. `.github/workflows/ci.yml`에 JaCoCo 테스트 커버리지 리포트 생성·아티팩트 업로드 및 정적 분석(Checkstyle 또는 SpotBugs) 검증 단계 추가.
  - **완료 기준 (DoD)**:
    - `docker build` 이미지 생성 및 컨테이너 기동(`/api/health` `200 OK`) 확인, `./gradlew clean check jacocoTestReport --no-daemon` 통과 및 CI 워크플로 검증 완료.

### [PM]

- [ ] `TASK-P09-PM-02` Phase 09 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - **Phase**: Phase 09 | **담당**: PM | **우선순위**: P1
  - **목표**: `TASK-P09-DEV-01`~`DEV-02`, `TASK-P09-QA-01` 완료 산출물과 명세-구현 정합성(48개 API, 26개 `ErrorCode`)을 최종 검수하고, `API_SPEC.md` 구현 완료 상태 현행화·`README.md`/`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*` 최종 동기화를 완료한다.

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P09-PM-01` Phase 09~12 확장 마스터 로드맵 확정, Phase 09 `SRS.md`/`API_SPEC.md` v1.5.0 개정, WBS 할당 및 프론트엔드 문서 동기화 (완료일: 2026-11-19)
  - 핵심 결과: F1~F12 전체 확장 기능을 4개 Phase(`Phase 09: F6·F7·F8` → `Phase 10: F1·F2·F3` → `Phase 11: F4·F10·F12` → `Phase 12: F9·F11·F5`)로 분할한 마스터 로드맵을 `README.md`에 확정 반영하고, Phase 09 도메인·API 명세(`SRS.md`/`API_SPEC.md` v1.5.0: 48개 엔드포인트, 26개 `ErrorCode`), WBS 4건(`DEV-01~02`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 3종 동기화를 완료함.
  - 검증 범위: 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_09.md` 보관·`Recent Completions` 5건 제한 및 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)

- [x] `TASK-P08-PM-02` Phase 08 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화 (완료일: 2026-11-19)
  - 핵심 결과: `TASK-P08-DEV-01~02` 및 `TASK-P08-QA-01` 완료 산출물과 명세-구현 정합성(42개 엔드포인트, 25개 표준 `ErrorCode`)을 검수하고, `README.md` Phase 08 로드맵·`FEATURES.md` 변경 이력 반영, 양방향 `API_SPEC.md`·`FRONTEND_HANDOFF.md`·`PROJECT_OVERVIEW.md` 구현 완료 상태 현행화 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 4절 `완료(Resolved)` 전환을 완료함.
  - 검증 범위: `.\gradlew.bat test check --no-daemon` 전체 46개 클래스 / 227개 테스트 통과 재확인 및 관련 문서 10종 UTF-8·CJK 0건·링크·`API_SPEC.md` 정합성·`TASKS_PHASE_08.md` 원문 보관·`Recent Completions` 5건 제한·제품 소스 코드 무변경 검증 완료.
  - 원문 링크: [TASKS_PHASE_08.md](archive/TASKS_PHASE_08.md)

- [x] `TASK-P08-QA-01` Phase 08 회원탈퇴(옵션 A)·비밀번호 변경·일괄 복약 체크(`batch-status`) 및 `CAREGIVER_TAKEN_ALERT` 통합 E2E QA 검증 (완료일: 2026-11-19)
  - 핵심 결과: `Phase08AccountLifecycleBatchIntakeAlertIntegrationTest`를 신설하여 `LOCAL` 비밀번호 변경(기존 Refresh 세션 폐기·재로그인), 회원탈퇴(옵션 A Hard Delete + 양방향 FK 정리·타인 프로필 `checkedByUser = NULL` 복약 이력 보존·소유 프로필 하위 연쇄 삭제·동일 이메일/소셜 식별자 재가입), 일괄 복약 상태 체크(`PATCH .../intake-logs/batch-status` 1~30건 경계·중복 ID 제거·혼합 상태 `alreadyUpdated = true` 멱등 건너뜀·수량 차감/복원·타 프로필/미존재 `404` 전체 롤백·RBAC), 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT` 본인·수신거부·미수락·회수 제외 필터링 및 공통/이종/미분류 페이로드·무전이 미발송)을 E2E로 검증하고 `FEATURES.md` 기능 카탈로그·변경 이력을 갱신함.
  - 검증 범위: `.\gradlew.bat clean test check --no-daemon` 전체 46개 테스트 클래스 / 227개 테스트 케이스 100% 통과(통과 227, 실패 0, 오류 0, 건너뜀 0) 및 로컬 PostgreSQL 18·Redis 연동 실서버(`--server.port=18080`) 스모크 검증 완료.
  - 원문 링크: [TASKS_PHASE_08.md](archive/TASKS_PHASE_08.md)

- [x] `TASK-P08-DEV-02` 일괄 복약 상태 체크(`PATCH .../intake-logs/batch-status`) 및 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT`) 구현 (완료일: 2026-11-19, GitHub Issue #21)
  - 핵심 결과: `IntakeBatchStatusUpdateRequest`·`IntakeBatchStatusItemResponse`·`IntakeBatchStatusUpdateResponse`, `IntakeLogRepository.findAllWithDetailsByIdInAndProfileId`, `IntakeLogService.batchUpdateIntakeStatus` 및 `IntakeLogController.batchUpdateIntakeStatus`를 구현함. `1`~`30`건 `logIds` 중복 제거, 미존재/타 프로필 포함 시 `404 INTAKE_LOG_NOT_FOUND` 전체 롤백, 기 동일 상태 항목 멱등 건너뜀(`alreadyUpdated = true`, 수량 불변)을 보장하고, 단건·일괄 `TAKEN` 신규 전이 시 체크 본인을 제외한 소유자 및 `ACCEPTED`(`receiveMissedAlert = true`) 보호자에게 `CAREGIVER_TAKEN_ALERT` Web Push를 비동기 발송하도록 구현함.
  - 검증 범위: `IntakeLogServiceTest`, `IntakeLogControllerTest`, `Phase06GroupBundleBatchIntegrationTest`, `NotificationSchedulerStatisticsIntegrationTest` 추가·보강 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 45개 테스트 클래스 224개 케이스 100% 통과(통과 224, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_08.md](archive/TASKS_PHASE_08.md)

- [x] `TASK-P08-DEV-01` 회원탈퇴(`DELETE /api/v1/users/me`, 옵션 A Hard Delete + FK 정리) 및 `LOCAL` 비밀번호 변경(`PATCH /api/v1/users/me/password`) 구현 (완료일: 2026-11-19, GitHub Issue #20)
  - 핵심 결과: `ErrorCode`에 `USER_PASSWORD_MISMATCH`·`USER_PASSWORD_CHANGE_NOT_ALLOWED`(총 25개)를 추가하고, `PATCH /api/v1/users/me/password`(`LOCAL` 현재 비밀번호 검증 + `BCrypt` 해시 갱신 + Redis Refresh Token 폐기, 소셜 계정 `400` 차단) 및 `DELETE /api/v1/users/me`(`LOCAL` 비밀번호 검증/소셜 즉시 탈퇴, 타인 프로필 `IntakeLog.checkedByUser = NULL` 해제 → 소유 프로필 하위 데이터 삭제 → 공유 `ProfileShare`·`PushSubscription`·`User` 물리 삭제 + Redis 토큰 폐기 및 `refresh_token` 쿠키 `Max-Age=0` 만료)를 구현함.
  - 검증 범위: `GlobalExceptionHandlerTest`, `UserServiceTest`, `AuthAndUserControllerSecurityTest`, `AuthAndProfileRbacIntegrationTest` 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 45개 테스트 클래스 224개 케이스 100% 통과(통과 224, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_08.md](archive/TASKS_PHASE_08.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
- [Phase 03 완료 보관 기록 (TASKS_PHASE_03.md)](archive/TASKS_PHASE_03.md)
- [Phase 04 완료 보관 기록 (TASKS_PHASE_04.md)](archive/TASKS_PHASE_04.md)
- [Phase 05 완료 보관 기록 (TASKS_PHASE_05.md)](archive/TASKS_PHASE_05.md)
- [Phase 06 완료 보관 기록 (TASKS_PHASE_06.md)](archive/TASKS_PHASE_06.md)
- [Phase 07 완료 보관 기록 (TASKS_PHASE_07.md)](archive/TASKS_PHASE_07.md)
- [Phase 08 완료 보관 기록 (TASKS_PHASE_08.md)](archive/TASKS_PHASE_08.md)
- [Phase 09 완료 보관 기록 (TASKS_PHASE_09.md)](archive/TASKS_PHASE_09.md)
