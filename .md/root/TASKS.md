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

- [ ] `TASK-P11-DEV-01` `F4` 병원·약국 제출용 통합 복약 요약 리포트 API (`GET /api/v1/profiles/{profileId}/reports/medical-summary`) 구현
  - **Phase**: Phase 11 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.7.0(`5.13` 2절) 및 `API_SPEC.md` v1.7.0(`13.1`) 계약에 따라 진료·약국 상담 시 제출할 수 있는 통합 복약 요약 리포트 API를 구현한다(DB 스키마 변경 없음).
  - **주요 구현 항목**:
    1. `GET /api/v1/profiles/{profileId}/reports/medical-summary?days=30`(`days`: `1`~`365`, 범위 이탈 시 `400 COMMON_INVALID_INPUT`, `VIEWER` 이상 권한) 컨트롤러·서비스·응답 DTO 구현.
    2. 대상자 기본 정보(`birthDate`·만 나이·`pregnantOrNursing`·`allergyMemo`), 활성 약물 목록(주성분·스케줄 요약 문자열·`daysRemaining`·`warnings`), 중복 제거된 전체 DUR/알레르기 경고 및 `consultationNotice`, 기간별 정기 순응도 요약, 기간별 PRN 요약(`totalPrnCount`, 약물별 횟수·`safetyOverrideCount`·`lastTakenAt`), 최근 이상반응·증상 메모(최신순 최대 50건)를 N+1 없이 집계 반환.
  - **완료 기준 (DoD)**:
    - 단위/통합 테스트(빈 프로필·만성질환 복합 프로필·DUR 교차경고 중복 제거·PRN/이상반응 집계·`days` 경계·RBAC) 작성 및 `./gradlew clean check` 100% 통과(Checkstyle 0건).

- [ ] `TASK-P11-DEV-02` `F10` 복약 스트릭·취약 시간대 인사이트 API (`GET .../statistics/insights`) 및 `F12` 복약 이력 CSV/JSON 백업 내보내기 API (`GET .../intake-logs/export`) 구현
  - **Phase**: Phase 11 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.7.0(`5.13` 3~4절) 및 `API_SPEC.md` v1.7.0(`13.2`~`13.3`) 계약에 따라 행동 인사이트 분석과 CSV/JSON 백업 다운로드 기능을 구현한다.
  - **주요 구현 항목**:
    1. `GET /api/v1/profiles/{profileId}/statistics/insights?startDate=&endDate=`(`VIEWER` 이상, 기본 최근 30일, 최대 365일): `currentStreakDays`(오늘 진행 중 미완료 시 어제부터 역산, 오늘 100% 완료 시 오늘 포함), `longestStreakDays`, 슬롯별(`MORNING`/`LUNCH`/`DINNER`/`BEDTIME`/`OTHER`) 순응도·누락률 및 `weakestTimeSlot` 산출.
    2. `GET /api/v1/profiles/{profileId}/intake-logs/export?startDate=&endDate=&format=csv|json&includePrn=true&bom=true`(`VIEWER` 이상, `startDate <= endDate`, 최대 `366`일):
       - `csv`: `Content-Type: text/csv; charset=UTF-8`, `Content-Disposition: attachment`, `bom=true` 시 UTF-8 BOM(`\uFEFF`) 포함, CSV Injection(`=`, `+`, `-`, `@`, `\t`, `\r` 선두 `'` 이스케이프) 및 RFC 4180 따옴표 이스케이프 적용.
       - `json`: `Content-Type: application/json; charset=UTF-8`, `Content-Disposition: attachment` + 표준 `ApiResponse<IntakeExportResponse>` 반환.
  - **완료 기준 (DoD)**:
    - 스트릭 경계(오늘 진행 중/완료·기록 없는 날·최장 스트릭), `weakestTimeSlot` 동률 처리, CSV BOM/CSV Injection/특수문자 이스케이프, JSON Export, `includePrn=false`, `366`일 초과 `400`, RBAC 테스트 작성 및 `./gradlew clean check` 100% 통과.

### [QA / DevOps]

- [ ] `TASK-P11-QA-01` Phase 11 진료 요약 리포트·스트릭/취약 시간대 인사이트·CSV/JSON 백업 내보내기 통합 E2E QA 검증
  - **Phase**: Phase 11 | **담당**: QA / DevOps | **우선순위**: P1
  - **목표**: `TASK-P11-DEV-01`~`DEV-02` 구현물을 `SRS.md`/`API_SPEC.md` v1.7.0 계약과 대조하고 독립 E2E 통합 테스트·전체 회귀·실서버 스모크 검증을 완료한 뒤 `FEATURES.md`를 갱신한다.
  - **주요 검증 항목**:
    1. `Phase11QaEndToEndVerificationTest` 신설: 진료 리포트 교차 집계(활성 약물·DUR·PRN·이상반응·`days` 경계), 스트릭/취약 시간대(비-KST 타임존·오늘 미완료 경계), CSV/JSON Export(UTF-8 BOM 바이트 검증·CSV Injection 페이로드 방어·`includePrn`·`366`일 경계·RBAC) 검증.
    2. `./gradlew clean check jacocoTestReport --no-daemon` 100% 통과(Checkstyle 0건) 및 로컬 PostgreSQL 18 + Redis `prod` 프로파일 실 API 스모크 검증 후 `FEATURES.md` 갱신.

### [PM]

- [ ] `TASK-P11-PM-02` Phase 11 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - **Phase**: Phase 11 | **담당**: PM | **우선순위**: P1
  - **목표**: `TASK-P11-DEV-01`~`DEV-02`, `TASK-P11-QA-01` 완료 산출물과 명세-구현 정합성(60개 API, 30개 `ErrorCode`)을 최종 검수하고, `API_SPEC.md` 구현 완료 상태 현행화·`README.md`/`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*` 최종 동기화를 완료한다.

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P11-PM-01` Phase 11(`F4` 진료 요약 리포트 · `F10` 스트릭/취약 시간대 인사이트 · `F12` CSV/JSON 백업 내보내기) `SRS.md`/`API_SPEC.md` v1.7.0 개정, WBS 할당 및 프론트엔드 문서 동기화 (완료일: 2026-11-19)
  - 핵심 결과: Phase 10 최종 검수본을 `main`/`origin/main`(`77e6500`)에 최신 동기화하고, Phase 11(병원·약국 제출용 복약 요약 리포트, 복약 스트릭·취약 시간대 패턴 인사이트, CSV/JSON 백업 내보내기 — DB 스키마 무변경)을 `SRS.md`/`API_SPEC.md` v1.7.0(60개 API, 30개 `ErrorCode`)에 확정 반영한 뒤 WBS 4건(`DEV-01~02`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 3종 동기화를 완료함.
  - 검증 범위: 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_11.md` 보관·`Recent Completions` 5건 제한 및 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_11.md](archive/TASKS_PHASE_11.md)

- [x] `TASK-P10-PM-02` Phase 10 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화 (완료일: 2026-11-19)
  - 핵심 결과: `TASK-P10-DEV-01`~`DEV-03` 및 `TASK-P10-QA-01` 완료 산출물과 명세-구현 정합성(57개 API, 30개 표준 `ErrorCode`, Flyway `V3`, PRN 안전 가드·리필/소진 D-Day·이상반응 메모·회원탈퇴 FK 정리)을 최종 검수하고, `API_SPEC.md`·`FEATURES.md`·`README.md` 릴리스 반영 및 `front/.md/docs/*` 3종 최종 동기화를 완료함.
  - 검증 범위: `.\gradlew.bat check --no-daemon` 전체 66개 클래스 / 299개 테스트 통과·Checkstyle 0건 재확인 및 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·`TASKS_PHASE_10.md` 6건 보관·`Recent Completions` 5건 제한·제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_10.md](archive/TASKS_PHASE_10.md)

- [x] `TASK-P10-QA-01` Phase 10 PRN·리필/소진 D-Day·이상반응 메모·회원탈퇴 FK 및 Flyway `V3` 통합 E2E QA 검증 (완료일: 2026-11-19)
  - 핵심 결과: 독립 QA E2E 테스트 `Phase10QaEndToEndVerificationTest`(3개 교차 도메인 시나리오: PRN 경계·`America/New_York` 타임존·수량 하한·인앱 알림함, 리필 `null` 초기화/`updateTotalQuantity=false`·혼합 스케줄 D-Day·PRN 배치 제외·`LOW_STOCK_ALERT` 재발송·대시보드 연동, 이상반응 태그 정규화/10개 초과 차단·`size=50` 클램핑·보호자 탈퇴 후 피보호자 Phase 10 조회 API NPE 무결성)를 신설하고, `FEATURES.md`에 Phase 10 기능을 반영함(`src/main/java` 무변경).
  - 검증 범위: `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 66개 클래스 / 299개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `92.15%`), 로컬 PostgreSQL 18 신규 DB(`1:SQL:true, 2:SQL:true, 3:SQL:true`) 및 기존 `phillog` DB(`1:BASELINE:true, 2:SQL:true, 3:SQL:true`) `prod` `ddl-auto: validate` 기동·실 API 라이브 스모크 검증 완료.
  - 원문 링크: [TASKS_PHASE_10.md](archive/TASKS_PHASE_10.md)

- [x] `TASK-P10-DEV-03` `F3` 복약 이상반응·증상 메모(`SymptomLog` CRUD) 및 회원탈퇴 Phase 10 FK 연쇄 정리 구현 (완료일: 2026-11-19)
  - 핵심 결과: `SymptomSeverity`(`MILD`/`MODERATE`/`SEVERE`), `SymptomLog`(`@JdbcTypeCode(SqlTypes.JSON)` `symptoms_json`), `SymptomLogRepository`·`SymptomLogService`·`SymptomLogController`(`POST`/`GET`/`PATCH`/`DELETE /api/v1/profiles/{profileId}/symptoms`, 기간·약물 필터·페이징, `medicationId`/`intakeLogId` 소속 프로필 검증 `404`, `VIEWER` 쓰기 `403`)를 구현하고, `UserService.withdrawMe()`에 Phase 10 3개 테이블 타인 프로필 작성자 FK `NULL` 해제 및 소유 프로필 역순 삭제를 반영함.
  - 검증 범위: `SymptomLogServiceTest`, `UserServiceTest`, `Phase10PrnRefillSymptomIntegrationTest` 및 `.\gradlew.bat clean check --no-daemon` 전체 65개 클래스 / 296개 테스트 100% 통과(Checkstyle 0건, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_10.md](archive/TASKS_PHASE_10.md)

- [x] `TASK-P10-DEV-02` `F2` 약물 리필(`MedicationRefillLog`), 소진 예정일(D-Day) 예측 및 `09:00 KST` `LOW_STOCK_ALERT` 스케줄러 구현 (완료일: 2026-11-19)
  - 핵심 결과: `MedicationRefillLog`·`MedicationRefillService`·`MedicationRefillController`(`POST .../refill`, `GET .../refills`, `remainingQuantity`/`totalQuantity` 가산 및 `lastLowStockAlertDate` 리셋), `MedicationDepletionCalculator`(요일 마스크·`INTERVAL_HOURS`별 D-Day 산출 + `MedicationService` N+1 방지 배치 전파), `IntakeReminderScheduler` 매일 `09:00 KST` 분산 락 기반 `LOW_STOCK_ALERT` 배치(`AFTER_COMMIT` Web Push + 인앱 이력 적재·중복 방지·`receiveLowStockAlert` 필터링)를 구현함.
  - 검증 범위: `MedicationDepletionCalculatorTest`, `MedicationRefillServiceTest`, `Phase10PrnRefillSymptomIntegrationTest` 및 `.\gradlew.bat clean check --no-daemon` 전체 65개 클래스 / 296개 테스트 100% 통과(Checkstyle 0건, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_10.md](archive/TASKS_PHASE_10.md)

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
- [Phase 11 완료 보관 기록 (TASKS_PHASE_11.md)](archive/TASKS_PHASE_11.md)
