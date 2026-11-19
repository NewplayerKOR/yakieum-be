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

- [x] `TASK-P11-DEV-02` `F10` 복약 스트릭·취약 시간대 인사이트 API (`GET .../statistics/insights`) 및 `F12` 복약 이력 CSV/JSON 백업 내보내기 API (`GET .../intake-logs/export`) 구현 (완료일: 2026-11-19)
  - 핵심 결과: `IntakeStatisticsService`/`IntakeStatisticsController`에 `GET /api/v1/profiles/{profileId}/statistics/insights`(사용자 `timezone` 기준 기본 최근 30일·최대 365일, 오늘 진행 중 미완료 어제 역산/오늘 100% 완료 오늘 포함 스트릭, `MORNING`~`OTHER` 슬롯별 순응도·누락률 및 동률 시 `missedCount` 우선 `weakestTimeSlot`)를 확장하고, `IntakeExportService`/`IntakeExportController`로 `GET /api/v1/profiles/{profileId}/intake-logs/export`(`startDate <= endDate`·최대 366일, `csv` UTF-8 BOM + 수식 주입 6종 선두 `'` 방어 + RFC 4180 이스케이프, `json` `ApiResponse<IntakeExportResponse>`, `includePrn` 필터, N+1 방지 `JOIN FETCH`)를 구현함.
  - 검증 범위: `IntakeStatisticsServiceTest`, `IntakeExportServiceTest`, `Phase11ReportInsightsExportIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 69개 클래스 / 312개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `92.16%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_11.md](archive/TASKS_PHASE_11.md)

- [x] `TASK-P11-DEV-01` `F4` 병원·약국 제출용 통합 복약 요약 리포트 API (`GET /api/v1/profiles/{profileId}/reports/medical-summary`) 구현 (완료일: 2026-11-19)
  - 핵심 결과: `com.phillog.domain.report`(`MedicalReportController`, `MedicalReportService`, `MedicalSummaryReportResponse`) 및 `SymptomLogRepository.findRecentWithMedicationByProfileIdAndOccurredAtRange`를 신설하여 DB 스키마 무변경으로 대상자 기본 정보(만 나이·임부/수유부·알레르기 메모), 활성 약물(주성분·스케줄 요약·`daysRemaining`·개별 `warnings`), 양방향 교차 DUR 경고 중복 제거(`DANGER` 우선 정렬·`consultationNotice`), 기간별 정기 순응도·PRN 요약·최근 이상반응(최대 50건)을 N+1 없이 단일 응답으로 집계 반환하도록 구현함.
  - 검증 범위: `MedicalReportServiceTest`, `Phase11ReportInsightsExportIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 69개 클래스 / 312개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `92.16%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_11.md](archive/TASKS_PHASE_11.md)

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
