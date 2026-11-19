# TASKS_PHASE_11.md - Phase 11 완료 작업 원문 보관

- **대상 Phase**: Phase 11 (진료·약국 리포트, 행동 인사이트 & 데이터 내보내기: F4 병원·약국용 복약 요약 리포트, F10 복약 스트릭·취약 시간대 인사이트, F12 복약 이력 CSV/JSON 백업 내보내기)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P11-PM-01` Phase 11(`F4` 진료 요약 리포트 · `F10` 스트릭/취약 시간대 인사이트 · `F12` CSV/JSON 백업 내보내기) `SRS.md`/`API_SPEC.md` v1.7.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 11
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**:
    1. Phase 10 최종 검수본(`TASK-P10-QA-01`, `TASK-P10-PM-02`)을 `main`/`origin/main`(`77e6500`)에 최신 동기화한다.
    2. Phase 11(`F4` 병원·약국 제출용 통합 복약 요약 리포트, `F10` 복약 스트릭·시간대별 취약 패턴 인사이트, `F12` 복약 이력 CSV/JSON 백업 내보내기 — DB 스키마 무변경)의 도메인 규칙 및 REST API 계약을 `SRS.md` v1.7.0 및 `API_SPEC.md` v1.7.0(60개 엔드포인트, 30개 표준 `ErrorCode`)에 확정 반영한다.
    3. `TASKS.md`에 Phase 11 실행 WBS 4건(`TASK-P11-DEV-01`, `TASK-P11-DEV-02`, `TASK-P11-QA-01`, `TASK-P11-PM-02`)을 등록하고 `front/.md/docs/*` 전달 문서 3종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`)을 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v1.7.0(`5.13`절) 및 `API_SPEC.md` v1.7.0(`13.1`~`13.3`절, 총 60개 API)에 Phase 11 3개 엔드포인트 계약·경계 검증·CSV Injection/BOM 방어 규칙이 명시된다.
    - `TASKS.md` Backlog에 Phase 11 DEV/QA/PM 작업 4건이 등록되고 `Recent Completions` 최대 5건 규칙이 유지된다.
    - `front/.md/docs/*` 3종이 최신 계약과 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `back` `main`/`origin/main`을 `77e6500`으로 최신 동기화 완료.
    - `SRS.md` v1.7.0, `API_SPEC.md` v1.7.0, `README.md`, `TASKS.md`, `archive/TASKS_PHASE_11.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 개정·동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정 문서 전체 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=4`·제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음 (구현·검증은 `TASK-P11-DEV-01`~`DEV-02` 및 `TASK-P11-QA-01`에서 수행).

- [x] `TASK-P11-DEV-01` `F4` 병원·약국 제출용 통합 복약 요약 리포트 API (`GET /api/v1/profiles/{profileId}/reports/medical-summary`) 구현
  - **Phase**: Phase 11
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `SRS.md` v1.7.0(`5.13` 2절) 및 `API_SPEC.md` v1.7.0(`13.1`) 계약에 따라 진료·약국 상담 시 제출할 수 있는 통합 복약 요약 리포트 API를 DB 스키마 변경 없이 구현한다.
  - **완료 기준 (DoD)**:
    - `GET /api/v1/profiles/{profileId}/reports/medical-summary?days=30`(`1`~`365`, `VIEWER` 이상) 컨트롤러·서비스·응답 DTO 구현.
    - 대상자 기본 정보·활성 약물 목록(주성분·스케줄 요약·`daysRemaining`·`warnings`)·중복 제거된 DUR/알레르기 경고 및 `consultationNotice`·정기 순응도·PRN 요약·최근 이상반응(최신순 최대 50건)을 N+1 없이 집계 반환.
    - 단위/통합 테스트 작성 및 `./gradlew clean check` 100% 통과(Checkstyle 0건).
  - **실제 결과**:
    - `SymptomLogRepository.findRecentWithMedicationByProfileIdAndOccurredAtRange`, `MedicalSummaryReportResponse`, `MedicalReportService`, `MedicalReportController` 구현 완료.
    - `MedicalReportServiceTest`(3건) 및 `Phase11ReportInsightsExportIntegrationTest` `F4` E2E 시나리오 작성 완료.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean check jacocoTestReport --no-daemon`: 전체 69개 클래스 / 312개 테스트 100% 통과(`Failures=0, Errors=0, Skipped=0`), `:checkstyleMain`/`:checkstyleTest` 0건, JaCoCo Line Coverage `92.16%`.
    - 수정·신규 파일 전체 UTF-8(No BOM)·치환문자(`U+FFFD`) 0건·CJK 0건 검증 완료.
  - **미실행 사항**: 없음 (독립 QA·실서버 스모크 검증은 `TASK-P11-QA-01`에서 수행).

- [x] `TASK-P11-DEV-02` `F10` 복약 스트릭·취약 시간대 인사이트 API (`GET .../statistics/insights`) 및 `F12` 복약 이력 CSV/JSON 백업 내보내기 API (`GET .../intake-logs/export`) 구현
  - **Phase**: Phase 11
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `SRS.md` v1.7.0(`5.13` 3~4절) 및 `API_SPEC.md` v1.7.0(`13.2`~`13.3`) 계약에 따라 행동 인사이트 분석과 CSV/JSON 백업 다운로드 기능을 구현한다.
  - **완료 기준 (DoD)**:
    - `GET /api/v1/profiles/{profileId}/statistics/insights?startDate=&endDate=`(`VIEWER` 이상, 기본 30일, 최대 365일): `currentStreakDays`, `longestStreakDays`, 슬롯별 순응도·누락률 및 `weakestTimeSlot`(동률 시 `missedCount` 높은 순) 산출.
    - `GET /api/v1/profiles/{profileId}/intake-logs/export?startDate=&endDate=&format=csv|json&includePrn=true&bom=true`(`VIEWER` 이상, `startDate <= endDate`, 최대 `366`일): CSV UTF-8 BOM + 수식 주입 방어(`=`, `+`, `-`, `@`, `\t`, `\r`) + RFC 4180 따옴표, JSON `ApiResponse<IntakeExportResponse>` 구현.
    - 단위/통합 테스트 작성 및 `./gradlew clean check` 100% 통과(Checkstyle 0건).
  - **실제 결과**:
    - `IntakeLogRepository` N+1 방지 쿼리 2건, `TimeSlotInsightResponse`, `IntakeInsightsResponse`, `IntakeStatisticsService.getInsights`, `IntakeStatisticsController.getInsights` 구현 완료.
    - `IntakeExportItemResponse`, `IntakeExportResponse`, `IntakeExportService`, `IntakeExportController` 구현 완료.
    - `IntakeStatisticsServiceTest`(3건 추가), `IntakeExportServiceTest`(4건), `Phase11ReportInsightsExportIntegrationTest` `F10`/`F12` E2E 시나리오 작성 완료.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean check jacocoTestReport --no-daemon`: 전체 69개 클래스 / 312개 테스트 100% 통과(`Failures=0, Errors=0, Skipped=0`), `:checkstyleMain`/`:checkstyleTest` 0건, JaCoCo Line Coverage `92.16%`.
    - 수정·신규 파일 전체 UTF-8(No BOM)·치환문자(`U+FFFD`) 0건·CJK 0건 검증 완료.
  - **미실행 사항**: 없음 (독립 QA·실서버 스모크 검증은 `TASK-P11-QA-01`에서 수행).

- [x] `TASK-P11-QA-01` Phase 11 진료 요약 리포트·스트릭/취약 시간대 인사이트·CSV/JSON 백업 내보내기 통합 E2E QA 검증
  - **Phase**: Phase 11
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `TASK-P11-DEV-01`~`DEV-02` 구현물을 `SRS.md`/`API_SPEC.md` v1.7.0 계약과 대조하고 독립 E2E 통합 테스트·전체 회귀·실서버 스모크 검증을 완료한 뒤 `FEATURES.md`를 갱신한다.
  - **완료 기준 (DoD)**:
    - `Phase11QaEndToEndVerificationTest` 신설: 진료 리포트 교차 집계(활성 약물·DUR·PRN·이상반응·`days` 경계), 스트릭/취약 시간대(비-KST 타임존·오늘 미완료/완료 경계), CSV/JSON Export(UTF-8 BOM 바이트 검증·CSV Injection 페이로드 방어·`includePrn`·`366`일 경계·RBAC) 검증.
    - `./gradlew clean check jacocoTestReport --no-daemon` 100% 통과(Checkstyle 0건) 및 로컬 PostgreSQL 18 + Redis `prod` 프로파일 실 API 스모크 검증 후 `FEATURES.md` 갱신.
  - **실제 결과**:
    - `src/test/java/com/phillog/domain/phase11/Phase11QaEndToEndVerificationTest.java` 신설(3건의 교차 도메인 E2E 시나리오: `F4` `days=0`/`1`/`365` 경계·비활성 약물 제외·이상반응 55건 적재 시 최신순 50건 상한 절삭·무경고 면책 고지·`PENDING` 공유자 `403`; `F10` `America/New_York` 타임존 기본 30일·빈 프로필·오늘 100% 달성 포함 3일 스트릭·동률 `50.0%` 시 `missedCount` 높은 `BEDTIME` 우선·`OTHER` 슬롯·역전/366일 초과 `400`; `F12` `bom=false` BOM 미포함 바이트·수식 주입 6종(`=`,`+`,`-`,`@`,`\t`,`\r`)+RFC 4180 쌍따옴표/줄바꿈 복합 이스케이프·`366`일 통과/`367`일 `400`·대문자 `format=JSON`·미지원 `xml` `400`·`checkedByUser=null` NPE 무결성).
    - `src/main/` 제품 코드 변경 `0`건으로 명세-구현 정합성 통과 확인 및 `.md/root/FEATURES.md` Phase 11 기능 카탈로그·Changelog 현행화 완료.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon`: `BUILD SUCCESSFUL in 48s`, JUnit XML `classes=70 tests=315 failures=0 errors=0 skipped=0`, Checkstyle `0`건, JaCoCo `INSTRUCTION 93.08%` / `LINE 92.18%` / `BRANCH 72.7%` / `METHOD 93.98%` / `CLASS 99.61%`.
    - 로컬 PostgreSQL 18.7 + Redis 7 `prod` 프로파일(`ddl-auto: validate`) 실서버 스모크: `/actuator/health` `UP`, 임시 회원 가입 후 정기 복약(`note="=SUM(A1:A2)"`)·PRN(`note="두통, 식후"`)·이상반응 등록 → `F4` 진료 요약 리포트(`meds=2, taken=1, prn=1, symptoms=1`) → `F10` 인사이트(`streak=1, weakest=MORNING`) → `F12` CSV(UTF-8 BOM `0xEF 0xBB 0xBF` + `'=SUM(A1:A2)` + `"두통, 식후"`) & JSON(`includePrn=false`, `totalCount=1`) → 임시 회원 탈퇴 완료(잔존 임시 회원 `0`건).
  - **미실행 사항**: 없음.


- [x] `TASK-P11-PM-02` Phase 11 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - **Phase**: Phase 11
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `TASK-P11-DEV-01`~`DEV-02` 및 `TASK-P11-QA-01` 완료 산출물과 명세-구현 정합성(60개 API, 30개 `ErrorCode`, DB 스키마 무변경)을 최종 검수하고, `API_SPEC.md` 구현 완료 상태 현행화·`README.md`/`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*` 최종 동기화를 완료한다.
  - **완료 기준 (DoD)**:
    - `MedicalReportController`, `IntakeStatisticsController`, `IntakeExportController` 구현이 `SRS.md`/`API_SPEC.md` v1.7.0 계약(60개 API, 30개 `ErrorCode`)과 100% 일치함을 확인한다.
    - `.\gradlew.bat check --no-daemon` 전체 70개 테스트 클래스 / 315개 테스트 케이스 100% 통과 및 Checkstyle 0건을 재확인한다.
    - `API_SPEC.md`, `FEATURES.md`, `README.md`, `TASKS.md`, `TASKS_PHASE_11.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`가 최신 완료 상태로 동기화되고 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - 신규·확장 컨트롤러 3종 명세 대조 검수 완료 및 `.\gradlew.bat check --no-daemon` 전체 `70개 클래스 / 315개 테스트` 통과·Checkstyle 0건 재확인 완료.
    - `API_SPEC.md` v1.7.0 구현 완료 상태 현행화, `FEATURES.md`·`README.md` 릴리스 반영, `TASKS.md` Backlog 종료(`OPEN_BACKLOG = 0`) 및 `front/.md/docs/*` 3종 최종 동기화 완료.
  - **검증 범위 및 증거**:
    - Gradle 품질 게이트 재검증: `.\gradlew.bat check --no-daemon` -> `BUILD SUCCESSFUL`, JUnit XML `CLASSES=70 TESTS=315 FAILURES=0 ERRORS=0 SKIPPED=0`.
    - 문서 무결성 검증: 수정 문서 전체 `BOM_FAIL=0`, `CJK=0`, `BROKEN=0`, 양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치, `TASKS.md` `RECENT=5`, `OPEN_BACKLOG=0`, `PHASE11_ARCHIVED=5`, 제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음.
