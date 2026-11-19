# TASKS_PHASE_10.md - Phase 10 완료 작업 원문 보관

- **대상 Phase**: Phase 10 (실생활 복약 관리 심화: F1 필요시 복용 PRN & 안전 가드, F2 약물 리필 & 소진 D-Day 예측·알림, F3 복약 이상반응·증상 메모)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P10-PM-01` Phase 10(`F1` PRN · `F2` 리필/소진 D-Day · `F3` 이상반응 메모) `SRS.md`/`API_SPEC.md` v1.6.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 10
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**:
    1. Phase 09 최종 검수(`TASK-P09-PM-02`)를 `main`/`origin/main`(`e8564f5`)에 최신 동기화한다.
    2. Phase 10(`F1` PRN 필요시 복용 & 최소 간격/1일 최대 횟수 안전 가드, `F2` 약물 리필 & 소진 예정일 D-Day 예측·`LOW_STOCK_ALERT` 알림, `F3` 복약 이상반응·증상 메모) 및 Flyway `V3__phase10_prn_refill_symptom.sql`·회원탈퇴 FK 연쇄 정리 규칙을 `SRS.md` v1.6.0 및 `API_SPEC.md` v1.6.0(57개 엔드포인트, 30개 표준 `ErrorCode`)에 확정 반영한다.
    3. `TASKS.md`에 Phase 10 실행 WBS 5건(`TASK-P10-DEV-01`~`DEV-03`, `TASK-P10-QA-01`, `TASK-P10-PM-02`)을 등록하고 `front/.md/docs/*` 전달 문서 3종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`)을 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v1.6.0에 `Medication` 확장·신규 3개 테이블 ERD 및 `5.12`절 규칙(Flyway `V3`, 회원탈퇴 정리 순서, PRN 안전 가드 `409`/`force=true`, 소진 D-Day 공식 및 `09:00 KST` `LOW_STOCK_ALERT`, `SymptomLog` CRUD)이 명시된다.
    - `API_SPEC.md` v1.6.0에 신규 9개 엔드포인트(`12.1`~`12.9`) 및 신규 에러 코드 4종(총 57개 API, 30개 `ErrorCode`)이 반영된다.
    - `TASKS.md` Backlog에 Phase 10 DEV/QA/PM 작업 5건이 등록되고 `Recent Completions` 최대 5건 규칙이 유지된다.
    - `front/.md/docs/*` 3종이 최신 계약과 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·링크·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `back` `main`/`origin/main`을 `e8564f5`로 최신 동기화 완료.
    - `SRS.md` v1.6.0, `API_SPEC.md` v1.6.0, `README.md`, `TASKS.md`, `archive/TASKS_PHASE_10.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 개정·동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정 문서 전체 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=5`·제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음 (구현·검증은 `TASK-P10-DEV-01`~`DEV-03` 및 `TASK-P10-QA-01`에서 수행).


- [x] `TASK-P10-DEV-01` Flyway `V3` 마이그레이션, `Medication` PRN/소진예측 필드 확장 및 `F1` 필요시 복용(`PrnIntakeLog`·안전 가드) 구현
  - **Phase**: Phase 10
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **GitHub Issue**: #36
  - **목표**: `SRS.md` v1.6.0(`5.12` 1~2절) 및 `API_SPEC.md` v1.6.0(`12.1`~`12.3`) 계약에 따라 Flyway `V3` 스키마와 PRN 필요시 복용 기능을 구현한다.
  - **실제 결과**:
    - `src/main/resources/db/migration/V3__phase10_prn_refill_symptom.sql` 작성(`medications` 4컬럼 확장 + `prn_intake_logs`, `medication_refill_logs`, `symptom_logs` 테이블·인덱스 생성).
    - `ErrorCode` 4종(`MEDICATION_NOT_PRN`, `PRN_SAFETY_GUARD_TRIGGERED`, `PRN_INTAKE_LOG_NOT_FOUND`, `SYMPTOM_LOG_NOT_FOUND` — 총 30종) 추가 및 `GlobalExceptionHandlerTest` 갱신.
    - `Medication` 엔티티에 `prn`(`@ColumnDefault("false")`), `minIntervalHours`, `maxDailyDoses`, `lastLowStockAlertDate` 추가 및 요청/응답 DTO 하위 호환 확장.
    - `PrnIntakeLog`·`PrnIntakeLogRepository`·`PrnIntakeLogService`·`PrnIntakeLogController` 구현(`POST`/`GET`/`DELETE /api/v1/profiles/{profileId}/intake-logs/prn`, 비-PRN `400`, 최소 간격·1일 최대 횟수 안전 가드 `409`/`force=true` 오버라이드, 수량 차감/복원, `AFTER_COMMIT` `CAREGIVER_TAKEN_ALERT`).
  - **검증 범위 및 증거**:
    - `PrnIntakeLogServiceTest`(4건), `GlobalExceptionHandlerTest`, `Phase10PrnRefillSymptomIntegrationTest` 및 `.\gradlew.bat clean check --no-daemon` 전체 65개 클래스 / 296개 테스트 100% 통과(Failures=0, Errors=0, Skipped=0, Checkstyle 0건).
  - **미실행 사항**: 실 PostgreSQL 18 `V3` 라이브 기동 검증은 `TASK-P10-QA-01` 범위에서 수행 예정.

- [x] `TASK-P10-DEV-02` `F2` 약물 리필(`MedicationRefillLog`), 소진 예정일(D-Day) 예측 및 `09:00 KST` `LOW_STOCK_ALERT` 스케줄러 구현
  - **Phase**: Phase 10
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **GitHub Issue**: #37
  - **목표**: `SRS.md` v1.6.0(`5.12` 3절) 및 `API_SPEC.md` v1.6.0(`12.4`~`12.5`) 계약에 따라 리필 등록/이력 조회, 소진 D-Day 예측 및 소진 임박 알림을 구현한다.
  - **실제 결과**:
    - `MedicationRefillLog`·`MedicationRefillLogRepository`·`MedicationRefillService`·`MedicationRefillController` 구현(`POST .../refill`, `GET .../refills`, `remainingQuantity`/`totalQuantity` 가산 및 `lastLowStockAlertDate = null` 리셋).
    - `MedicationDepletionCalculator` 구현(요일 마스크·`INTERVAL_HOURS`별 일평균 소비량·`daysRemaining`·`estimatedDepletionDate` 산출) 및 `MedicationService` N+1 방지 배치 조회로 `MedicationResponse` 전파.
    - `IntakeNotificationBatchService.processLowStockAlerts` 및 `IntakeReminderScheduler.runLowStockAlerts`(`09:00 KST`, `lock:scheduler:low-stock-alert`) 추가(`AFTER_COMMIT` `LOW_STOCK_ALERT` Web Push + 인앱 알림 적재, `lastLowStockAlertDate` 일일 중복 방지, `receiveLowStockAlert` 필터링).
  - **검증 범위 및 증거**:
    - `MedicationDepletionCalculatorTest`(4건), `MedicationRefillServiceTest`(2건), `Phase10PrnRefillSymptomIntegrationTest` 및 `.\gradlew.bat clean check --no-daemon` 전체 65개 클래스 / 296개 테스트 100% 통과(Failures=0, Errors=0, Skipped=0, Checkstyle 0건).
  - **미실행 사항**: 없음.

- [x] `TASK-P10-DEV-03` `F3` 복약 이상반응·증상 메모(`SymptomLog` CRUD) 및 회원탈퇴 Phase 10 FK 연쇄 정리 구현
  - **Phase**: Phase 10
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **GitHub Issue**: #38
  - **목표**: `SRS.md` v1.6.0(`5.12` 1·4절) 및 `API_SPEC.md` v1.6.0(`12.6`~`12.9`) 계약에 따라 이상반응·증상 메모 CRUD와 회원탈퇴 연쇄 정리를 완성한다.
  - **실제 결과**:
    - `com.phillog.domain.symptom` 도메인 신설(`SymptomSeverity`, `SymptomLog` `@JdbcTypeCode(SqlTypes.JSON)` `symptoms_json`, `SymptomLogRepository`, `SymptomLogService`, `SymptomLogController`: `POST`/`GET`/`PATCH`/`DELETE /api/v1/profiles/{profileId}/symptoms`, 기간·약물 필터·페이징, `medicationId`/`intakeLogId` 소속 프로필 검증 `404`, `VIEWER` 쓰기 `403`).
    - `UserService.withdrawMe()`에 타인 프로필 `prn_intake_logs.checked_by_user_id`·`medication_refill_logs.recorded_by_user_id`·`symptom_logs.recorded_by_user_id` `NULL` 해제 및 소유 프로필 `symptom_logs` → `prn_intake_logs` → `medication_refill_logs` 선행 삭제 반영.
  - **검증 범위 및 증거**:
    - `SymptomLogServiceTest`(4건), `UserServiceTest`, `Phase10PrnRefillSymptomIntegrationTest` 및 `.\gradlew.bat clean check --no-daemon` 전체 65개 클래스 / 296개 테스트 100% 통과(Failures=0, Errors=0, Skipped=0, Checkstyle 0건).
  - **미실행 사항**: 없음.

- [x] `TASK-P10-QA-01` Phase 10 PRN·리필/소진 D-Day·이상반응 메모·회원탈퇴 FK 및 Flyway `V3` 통합 E2E QA 검증
  - **Phase**: Phase 10
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `TASK-P10-DEV-01`~`DEV-03` 구현물을 `SRS.md`/`API_SPEC.md` v1.6.0 계약과 대조하고 전체 회귀 및 실 PostgreSQL 18 Flyway `V3`(`prod` `ddl-auto: validate`)를 검증한다.
  - **완료 기준 (DoD)**:
    - PRN 안전 가드(`minIntervalHours`·`maxDailyDoses` `409`/`force=true`), 리필·D-Day 예측·`LOW_STOCK_ALERT` 중복 방지 및 인앱 알림 연동, 이상반응 CRUD·RBAC, 회원탈퇴 FK 정리 독립 E2E 테스트 신설 및 `./gradlew clean check jacocoTestReport --no-daemon` 100% 통과.
    - 로컬 PostgreSQL 18 신규 DB(`V1`~`V3`) 및 기존 `phillog` DB(`V3` 증분 적용) 모두 `prod` `ddl-auto: validate` 기동·라이브 스모크 검증 후 `FEATURES.md` 갱신.
  - **실제 결과**:
    - `src/test/java/com/phillog/domain/phase10/Phase10QaEndToEndVerificationTest.java` 신설(3건의 교차 도메인 E2E 시나리오: PRN 최소 간격 경계 `3h59m` 차단/`4h00m` 통과·`America/New_York` 타임존 당일 초기화·수량 하한 `0.00`·삭제 `404`/RBAC·인앱 알림함 연동; 리필 `remainingQuantity=null` 초기화/`updateTotalQuantity=false`·`INTERVAL_HOURS`+요일 마스크 혼합 D-Day·PRN 배치 제외·`LOW_STOCK_ALERT` 리셋 재발송·대시보드 `unreadNotificationCount` 연동; 이상반응 태그 정규화/10개 초과 `400`·타 프로필 `intakeLogId` `404`·`size=50` 클램핑·보호자 탈퇴 후 피보호자 Phase 10 조회 API 3종 `null` 작성자 NPE 무결성).
    - `src/main/java` 제품 코드 변경 `0`건으로 명세-구현 정합성 통과 확인 및 `.md/root/FEATURES.md` Phase 10 3종 카탈로그·Changelog 현행화 완료.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean check jacocoTestReport --no-daemon`: `BUILD SUCCESSFUL in 48s`, JUnit XML `classes=66 tests=299 failures=0 errors=0 skipped=0`, Checkstyle `0`건, JaCoCo `INSTRUCTION 92.98%` / `LINE 92.15%` / `BRANCH 73.06%` / `METHOD 94.11%` / `CLASS 99.57%`.
    - 로컬 PostgreSQL 18.7 + Redis 7 실서버 `prod` 프로파일(`ddl-auto: validate`) 라이브 검증:
      - 신규 임시 DB(`phillog_p10_verify`): `flyway_schema_history` `1:SQL:true, 2:SQL:true, 3:SQL:true`, Phase 10 3개 테이블 생성 및 `/actuator/health` `UP` 확인 후 임시 DB 삭제.
      - 기존 `phillog` DB: `flyway_schema_history` `1:BASELINE:true, 2:SQL:true, 3:SQL:true` 증분 적용, `/actuator/health` `UP`, 실 API 라이브 스모크(PRN 기록/`409`/`force=true`/삭제 + 정기 스케줄·리필/D-Day + `SymptomLog` PostgreSQL `JSONB` CRUD + 임시 회원 탈퇴 FK 연쇄 정리) 전 항목 통과 및 임시 데이터 잔존 `0`건 확인.
  - **미실행 사항**: 없음.


- [x] `TASK-P10-PM-02` Phase 10 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - **Phase**: Phase 10
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `TASK-P10-DEV-01`~`DEV-03` 및 `TASK-P10-QA-01` 완료 산출물과 명세-구현 정합성(57개 API, 30개 `ErrorCode`, Flyway `V3`, 회원탈퇴 FK 연쇄 정리)을 최종 검수하고, `API_SPEC.md` 구현 완료 상태 현행화·`README.md`/`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*` 최종 동기화를 완료한다.
  - **완료 기준 (DoD)**:
    - `PrnIntakeLogController`, `MedicationRefillController`, `SymptomLogController`, `ErrorCode`(30종) 구현이 `SRS.md`/`API_SPEC.md` v1.6.0 계약과 100% 일치함을 확인한다.
    - `.\gradlew.bat check --no-daemon` 전체 66개 테스트 클래스 / 299개 테스트 케이스 100% 통과 및 Checkstyle 0건을 재확인한다.
    - `API_SPEC.md`, `FEATURES.md`, `README.md`, `TASKS.md`, `TASKS_PHASE_10.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`가 최신 완료 상태로 동기화되고 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - 신규 컨트롤러 3종 및 `ErrorCode`(30종) 명세 대조 검수 완료, `.\gradlew.bat check --no-daemon` 전체 `66개 클래스 / 299개 테스트` 통과·Checkstyle 0건 재확인 완료.
    - `API_SPEC.md` v1.6.0 구현 완료 상태 현행화, `FEATURES.md`·`README.md` 릴리스 반영, `TASKS.md` Backlog 종료(`OPEN_BACKLOG = 0`) 및 `front/.md/docs/*` 3종 최종 동기화 완료.
  - **검증 범위 및 증거**:
    - Gradle 품질 게이트 재검증: `.\gradlew.bat check --no-daemon` -> `BUILD SUCCESSFUL`, JUnit XML `CLASSES=66 TESTS=299 FAILURES=0 ERRORS=0 SKIPPED=0`.
    - 문서 무결성 검증: 수정 문서 전체 `BOM_FAIL=0`, `CJK=0`, `BROKEN=0`, 양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치, `TASKS.md` `RECENT=5`, `OPEN_BACKLOG=0`, `PHASE10_ARCHIVED=6`, 제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음.
