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

- [ ] `TASK-P10-DEV-01` Flyway `V3` 마이그레이션, `Medication` PRN/소진예측 필드 확장 및 `F1` 필요시 복용(`PrnIntakeLog`·안전 가드) 구현
  - **Phase**: Phase 10 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.6.0(`5.12` 1~2절) 및 `API_SPEC.md` v1.6.0(`12.1`~`12.3`) 계약에 따라 Flyway `V3` 스키마와 PRN 필요시 복용 기능을 구현한다.
  - **주요 구현 항목**:
    1. `src/main/resources/db/migration/V3__phase10_prn_refill_symptom.sql` 작성(`medications` 컬럼 4종 추가 + `prn_intake_logs`, `medication_refill_logs`, `symptom_logs` 테이블 및 인덱스 생성).
    2. `ErrorCode` 4종 추가(`MEDICATION_NOT_PRN`, `PRN_SAFETY_GUARD_TRIGGERED`, `PRN_INTAKE_LOG_NOT_FOUND`, `SYMPTOM_LOG_NOT_FOUND` — 총 30종).
    3. `Medication` 엔티티에 `prn`(`@ColumnDefault("false")`), `minIntervalHours`, `maxDailyDoses`, `lastLowStockAlertDate` 추가 및 등록/수정 요청·응답 DTO 하위 호환 확장.
    4. `PrnIntakeLog` 엔티티·Repository·Service·Controller 구현: `POST /api/v1/profiles/{profileId}/intake-logs/prn`(`prn=false` `400`, 최소 간격/1일 최대 횟수 위반 시 `force=false` `409 PRN_SAFETY_GUARD_TRIGGERED` / `force=true` `safetyOverride=true`, 수량 차감, `AFTER_COMMIT` `CAREGIVER_TAKEN_ALERT`), `GET .../prn`, `DELETE .../prn/{prnLogId}`(수량 복원).
  - **완료 기준 (DoD)**:
    - 단위/통합 테스트(PRN 안전 가드 `409`/`force=true`, 비-PRN 차단 `400`, 수량 차감/복원, RBAC, 대리 복약 알림) 작성 및 `./gradlew clean check` 100% 통과(Checkstyle 0건).

- [ ] `TASK-P10-DEV-02` `F2` 약물 리필(`MedicationRefillLog`), 소진 예정일(D-Day) 예측 및 `09:00 KST` `LOW_STOCK_ALERT` 스케줄러 구현
  - **Phase**: Phase 10 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.6.0(`5.12` 3절) 및 `API_SPEC.md` v1.6.0(`12.4`~`12.5`) 계약에 따라 리필 등록/이력 조회, 소진 D-Day 예측 및 소진 임박 알림을 구현한다.
  - **주요 구현 항목**:
    1. `MedicationRefillLog` 엔티티·Repository·Service·Controller 구현: `POST /api/v1/profiles/{profileId}/medications/{medicationId}/refill`(`remainingQuantity` 가산, `updateTotalQuantity` 선택 가산, `lastLowStockAlertDate = null` 리셋) 및 `GET .../refills`.
    2. 활성 정기 스케줄 기반 `estimatedDailyConsumption`, `daysRemaining`, `estimatedDepletionDate` 산출 로직 구현 및 `MedicationResponse` 전파(N+1 방지 배치 조회 적용).
    3. `IntakeReminderScheduler`에 매일 `09:00 KST` Redis 분산 락 기반 `LOW_STOCK_ALERT` 배치 추가(`active=true, prn=false, lastLowStockAlertDate != today` 중 `daysRemaining <= 3 || lowStockWarning` 대상 → `AFTER_COMMIT` Web Push + 인앱 알림 발송 및 `lastLowStockAlertDate` 갱신).
  - **완료 기준 (DoD)**:
    - 리필 수량/이력, 스케줄 유형별(요일 마스크·간격) D-Day 산출, `LOW_STOCK_ALERT` 중복 방지·`receiveLowStockAlert` 토글 필터링 테스트 작성 및 `./gradlew clean check` 100% 통과.

- [ ] `TASK-P10-DEV-03` `F3` 복약 이상반응·증상 메모(`SymptomLog` CRUD) 및 회원탈퇴 Phase 10 FK 연쇄 정리 구현
  - **Phase**: Phase 10 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.6.0(`5.12` 1·4절) 및 `API_SPEC.md` v1.6.0(`12.6`~`12.9`) 계약에 따라 이상반응·증상 메모 CRUD와 회원탈퇴 연쇄 정리를 완성한다.
  - **주요 구현 항목**:
    1. `SymptomSeverity`(`MILD`, `MODERATE`, `SEVERE`), `SymptomLog` 엔티티(`@JdbcTypeCode(SqlTypes.JSON)` `symptoms`), Repository·Service·Controller 구현: `POST`/`GET`(기간·약물 필터, 페이징)/`PATCH`/`DELETE /api/v1/profiles/{profileId}/symptoms`.
    2. 선택적 `medicationId`·`intakeLogId` 소속 프로필 검증(`404`) 및 RBAC(`VIEWER` 쓰기 `403`) 적용.
    3. `UserService.withdrawMe()`에 타인 프로필 `prn_intake_logs.checked_by_user_id`·`medication_refill_logs.recorded_by_user_id`·`symptom_logs.recorded_by_user_id` `NULL` 해제 및 소유 프로필 `symptom_logs` → `prn_intake_logs` → `medication_refill_logs` 선행 삭제 반영.
  - **완료 기준 (DoD)**:
    - 이상반응 CRUD·필터·소속 검증, Phase 10 3개 테이블 데이터 보유 상태에서 회원탈퇴(본인 데이터 삭제 + 타인 프로필 이력 보존) 통합 테스트 작성 및 `./gradlew clean check` 100% 통과.

### [QA / DevOps]

- [ ] `TASK-P10-QA-01` Phase 10 PRN·리필/소진 D-Day·이상반응 메모·회원탈퇴 FK 및 Flyway `V3` 통합 E2E QA 검증
  - **Phase**: Phase 10 | **담당**: QA / DevOps | **우선순위**: P1
  - **목표**: `TASK-P10-DEV-01`~`DEV-03` 구현물을 `SRS.md`/`API_SPEC.md` v1.6.0 계약과 대조하고 전체 회귀 및 실 PostgreSQL 18 Flyway `V3`(`prod` `ddl-auto: validate`)를 검증한다.
  - **주요 검증 항목**:
    1. PRN 안전 가드(`minIntervalHours`·`maxDailyDoses` `409`/`force=true`), 리필·D-Day 예측·`LOW_STOCK_ALERT` 중복 방지 및 인앱 알림 연동, 이상반응 CRUD·RBAC, 회원탈퇴 FK 정리 E2E 테스트 신설 및 `./gradlew clean check jacocoTestReport --no-daemon` 100% 통과.
    2. 로컬 PostgreSQL 18 신규 DB(`V1`~`V3`) 및 기존 `phillog` DB(`V3` 증분 적용) 모두 `prod` `ddl-auto: validate` 기동·라이브 스모크 검증 후 `FEATURES.md` 갱신.

### [PM]

- [ ] `TASK-P10-PM-02` Phase 10 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - **Phase**: Phase 10 | **담당**: PM | **우선순위**: P1
  - **목표**: `TASK-P10-DEV-01`~`DEV-03`, `TASK-P10-QA-01` 완료 산출물과 명세-구현 정합성(57개 API, 30개 `ErrorCode`)을 최종 검수하고, `API_SPEC.md` 구현 완료 상태 현행화·`README.md`/`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*` 최종 동기화를 완료한다.

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P10-PM-01` Phase 10(`F1` PRN · `F2` 리필/소진 D-Day · `F3` 이상반응 메모) `SRS.md`/`API_SPEC.md` v1.6.0 개정, WBS 할당 및 프론트엔드 문서 동기화 (완료일: 2026-11-19)
  - 핵심 결과: Phase 09 최종 검수본을 `main`/`origin/main`(`e8564f5`)에 최신 동기화하고, Phase 10 실생활 복약 관리 심화(PRN 필요시 복용·안전 가드, 약물 리필·소진 D-Day 예측·`LOW_STOCK_ALERT`, 복약 이상반응·증상 메모, Flyway `V3`, 회원탈퇴 FK 정리)를 `SRS.md`/`API_SPEC.md` v1.6.0(57개 API, 30개 `ErrorCode`)에 확정 반영한 뒤 WBS 5건(`DEV-01~03`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 3종 동기화를 완료함.
  - 검증 범위: 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_10.md` 보관·`Recent Completions` 5건 제한 및 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_10.md](archive/TASKS_PHASE_10.md)

- [x] `TASK-P09-PM-02` Phase 09 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화 (완료일: 2026-11-19)
  - 핵심 결과: `TASK-P09-DEV-01`~`DEV-05` 및 `TASK-P09-QA-01`~`QA-03` 완료 산출물과 명세-구현 정합성(48개 API, 26개 표준 `ErrorCode`, CORS·Access Token 즉시 무효화·Rate Limiting·Flyway/Actuator/Docker/CI)을 최종 검수하고, `API_SPEC.md`·`FEATURES.md`·`README.md` 릴리스 반영 및 `front/.md/docs/*` 3종 최종 동기화를 완료함.
  - 검증 범위: `.\gradlew.bat check --no-daemon` 전체 60개 클래스 / 279개 테스트 통과·Checkstyle 0건 재확인 및 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·`TASKS_PHASE_09.md` 보관·`Recent Completions` 5건 제한·제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)

- [x] `TASK-P09-QA-03` 프로덕션 멀티스테이지 `Dockerfile` 구축 및 GitHub Actions CI 커버리지(JaCoCo)·정적 분석 고도화 (완료일: 2026-11-19)
  - 핵심 결과: JDK 25(`eclipse-temurin:25-jdk-noble`) 빌드 → JRE 25(`eclipse-temurin:25-jre-noble`) non-root(`app`) 실행·`HEALTHCHECK`(`/api/health`)·`MaxRAMPercentage=75.0`·`SIGTERM` Graceful Shutdown 기반 멀티스테이지 `Dockerfile` 및 `.dockerignore`를 구축함. `build.gradle.kts`에 JaCoCo(`0.8.14`, XML/HTML 리포트) 및 Checkstyle(`10.26.1`, `config/checkstyle/checkstyle.xml`)을 도입하고 미사용 import 8건 및 `DrugSyncOrchestratorTest` 비동기 레이스 컨디션을 정리했으며, `.github/workflows/ci.yml`에 `./gradlew clean check jacocoTestReport --no-daemon`, 리포트 아티팩트 업로드 및 `docker-build-verify` 잡을 반영함.
  - 검증 범위: `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 60개 테스트 클래스 / 279개 테스트 케이스 100% 통과(Checkstyle 0건, JaCoCo Line `91.93%` / Instruction `92.81%` / Branch `73.63%`) 및 실제 `docker build`·컨테이너 기동(`user=app`, `prod` 프로파일 `/api/health` `200 OK`, `/actuator/health` DB/Redis `UP`) 확인 완료.
  - 원문 링크: [TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)

- [x] `TASK-P09-QA-02` 운영 DB 마이그레이션(Flyway) 도입 및 Spring Boot Actuator · Micrometer 관측성 구축 (완료일: 2026-11-19)
  - 핵심 결과: `spring-boot-starter-flyway` + `flyway-database-postgresql` 도입 및 기준 스키마 `V1__init.sql`·`V2__add_drug_caches_pg_trgm_index.sql` 작성(`baseline-on-migrate: true`, `test` H2 비활성화). `spring-boot-starter-actuator` + `micrometer-registry-prometheus` 추가, `ActuatorSecurityProperties`·`SecurityConfig` 기반 `/actuator/health` 프로브 허용 및 `/actuator/metrics`·`/actuator/prometheus` 내부망 CIDR 전용 보안 경계 적용, `DrugSyncOrchestrator`에 식약처 OpenAPI 응답 지연(`phillog.mfds.api.duration`) 및 SWR 메트릭(`phillog.drug.swr.*`) 계측 및 `.env.example`·`README.md` 운영 가이드 반영 완료.
  - 검증 범위: `Phase09FlywayAndActuatorIntegrationTest` 신설 후 `.\gradlew.bat clean test check bootJar --no-daemon` 전체 60개 테스트 클래스 / 279개 테스트 케이스 100% 통과(통과 279, 실패 0, 오류 0, 건너뜀 0), 로컬 PostgreSQL 18 신규 빈 DB(`V1`+`V2`) 및 기존 `phillog` DB(`baseline-on-migrate`+`V2`) 양쪽 모두 `prod` `ddl-auto: validate` 기동 및 `/actuator/health`(DB/Redis `UP`)·`/actuator/metrics`(HikariCP·SWR)·`/actuator/prometheus` 라이브 검증 통과.
  - 원문 링크: [TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)

- [x] `TASK-P09-QA-01` Phase 09 방해 금지 시간·인앱 알림 이력함·가족 전체 오늘 대시보드 통합 E2E QA 검증 (완료일: 2026-11-19)
  - 핵심 결과: `SRS.md`/`API_SPEC.md` v1.5.0 계약 대조 및 독립 QA E2E 통합 테스트 `Phase09QaEndToEndVerificationTest`(주간 방해 금지 경계·비-KST 타임존·`pushEnabled=false`·미복용 AND 조건, `CAREGIVER_TAKEN_ALERT`×인앱 이력함 `size=50` 상한×대시보드 `unreadNotificationCount` 연동, 대시보드 과거/당일 경계·`nextPendingTime`·회원탈퇴 타인 알림 격리) 신설 완료. 로컬 PostgreSQL 18(`ddl-auto: update`) + Redis 라이브 스모크에서 `users` 신규 7개 컬럼·`notification_logs` 인덱스·`drug_caches_pg_trgm_index.sql` GIN 인덱스 2종·CORS·회원탈퇴 FK 삭제 및 구 Access Token `401` 차단을 검증하고 `FEATURES.md`를 갱신함.
  - 검증 범위: 제품 코드(`src/main/java`) 무변경 상태에서 `.\gradlew.bat clean test check --no-daemon` 전체 59개 테스트 클래스 / 275개 테스트 케이스 100% 통과(통과 275, 실패 0, 오류 0, 건너뜀 0) 및 실 PostgreSQL 18 + Redis 라이브 스모크 통과 확인.
  - 원문 링크: [TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)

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
- [Phase 10 완료 보관 기록 (TASKS_PHASE_10.md)](archive/TASKS_PHASE_10.md)
