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

- [ ] `TASK-P12-DEV-01` `ErrorCode` 3종 확장(총 33종) 및 `F9` 식약처 낱알 식별 검색(`GET /api/v1/drugs/identify`) 구현
  - **Phase**: Phase 12 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.8.0(`5.14` 1~2절) 및 `API_SPEC.md` v1.8.0(`14.1`) 계약에 따라 표준 에러 코드 3종을 추가하고 낱알 식별 검색 API를 구현한다(DB 스키마 무변경).
  - **주요 구현 항목**:
    1. `ErrorCode` 3종 추가(`AUTH_PASSWORD_RESET_TOKEN_INVALID`, `OCR_INVALID_IMAGE`, `OCR_EXTERNAL_API_ERROR` — 총 33종) 및 `GlobalExceptionHandlerTest` 갱신.
    2. `PillIdentificationClient` 인터페이스, `MfdsPillIdentificationClient`(식약처 `MdcinGrnIdntfcInfoService01` 연동, API 키·활성화 시 사용) 및 `MockPillIdentificationClient`(로컬·테스트·키 미설정 기본 어댑터) 구현.
    3. `GET /api/v1/drugs/identify?shape=&color=&printFront=&printBack=&page=0&size=20`(최소 1개 조건 필수, 모두 공백 시 `400 COMMON_INVALID_INPUT`, `size` 최대 50, Redis 6시간 Fail-Open 캐싱, 외부 장애 `502 DRUG_EXTERNAL_API_ERROR`) 구현.
  - **완료 기준 (DoD)**:
    - 단위/통합 테스트(조건 누락 `400`, 필터 조합, Redis 캐시 히트/Fail-Open, 외부 장애 `502`) 작성 및 `./gradlew clean check` 100% 통과(Checkstyle 0건).

- [ ] `TASK-P12-DEV-02` `F11` 이메일 기반 비밀번호 찾기·재설정(`POST /api/v1/auth/password-reset/request`, `confirm`) 구현
  - **Phase**: Phase 12 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.8.0(`5.14` 3절) 및 `API_SPEC.md` v1.8.0(`14.2`~`14.3`) 계약에 따라 안전한 이메일 비밀번호 재설정 플로우를 구현한다.
  - **주요 구현 항목**:
    1. `PasswordResetMailSender` 인터페이스, `MockPasswordResetMailSender`(로컬·테스트 기본) 및 `SmtpPasswordResetMailSender`(SMTP 활성화 시 실발송) 구현.
    2. `POST /api/v1/auth/password-reset/request`: 미가입·소셜 계정에도 동일 `200 OK`(계정 열거 방지), `LOCAL` 회원만 `SecureRandom` 1회용 토큰을 Redis(`auth:password-reset:{token}`, TTL 15분) 저장 및 발송, `RateLimitFilter` IP별 `429` 적용.
    3. `POST /api/v1/auth/password-reset/confirm`: 미존재/만료/재사용 토큰 `400 AUTH_PASSWORD_RESET_TOKEN_INVALID`, `BCrypt` 해시 갱신 + Redis 토큰 즉시 삭제 + `RefreshTokenRevokeEvent`(`AFTER_COMMIT`)로 기존 Refresh/Access Token 즉시 무효화.
  - **완료 기준 (DoD)**:
    - 계정 열거 방지, 1회용 토큰 재사용 차단, 비밀번호 재설정 후 구 Access Token 즉시 `401` 차단 및 새 비밀번호 로그인 성공, IP Rate Limit `429` 테스트 작성 및 `./gradlew clean check` 100% 통과.

- [ ] `TASK-P12-DEV-03` `F5` 처방전·약봉투 OCR 초안 생성(`POST /api/v1/profiles/{profileId}/medications/ocr-draft`) 구현
  - **Phase**: Phase 12 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v1.8.0(`5.14` 4절) 및 `API_SPEC.md` v1.8.0(`14.4`) 계약에 따라 처방전·약봉투 이미지 OCR 초안 생성 및 식약처 매칭·DUR 자동 사전 점검 API를 구현한다.
  - **주요 구현 항목**:
    1. `PrescriptionOcrClient` 인터페이스, `MockPrescriptionOcrClient`(로컬·테스트 기본) 및 `ExternalVisionOcrClient`(외부 Vision API 키 주입 시 활성화, 장애 시 `502 OCR_EXTERNAL_API_ERROR`) 구현.
    2. `POST /api/v1/profiles/{profileId}/medications/ocr-draft`(`EDITOR` 이상, `multipart/form-data`, `image/jpeg`·`image/png`·`image/webp` 및 `10MB` 제한 검증 위반 시 `400 OCR_INVALID_IMAGE`, 디스크/DB 무저장 메모리 처리 후 즉시 폐기).
    3. 추출된 각 약품 후보에 `DrugService` 검색 매칭(`matchedDrug`) 연결 및 매칭 `itemSeq` 목록에 `MedicationService.checkDurSafety`(`durCheck`) 자동 실행 후 `PrescriptionOcrDraftResponse` 반환.
  - **완료 기준 (DoD)**:
    - 허용/비허용 MIME·빈 파일·10MB 초과 `400`, 외부 장애 `502`, 식약처 매칭+DUR 자동 점검, `VIEWER` `403` 차단 테스트 작성 및 `./gradlew clean check` 100% 통과.

### [QA / DevOps]

- [ ] `TASK-P12-QA-01` Phase 12 낱알식별·이메일 비밀번호 재설정·처방전 OCR 초안 통합 E2E QA 검증
  - **Phase**: Phase 12 | **담당**: QA / DevOps | **우선순위**: P1
  - **목표**: `TASK-P12-DEV-01`~`DEV-03` 구현물을 `SRS.md`/`API_SPEC.md` v1.8.0 계약과 대조하고 독립 E2E 통합 테스트·전체 회귀·실서버 스모크 검증 완료 후 `FEATURES.md`를 갱신한다.
  - **주요 검증 항목**:
    1. `Phase12QaEndToEndVerificationTest` 신설: `F9` 낱알식별 경계·캐시·`502`, `F11` 계정 열거 방지·1회용 재사용 차단·구 Access Token 즉시 `401`·Rate Limit `429`, `F5` 이미지 MIME/용량 검증·DUR 자동 점검·RBAC 검증.
    2. `./gradlew clean check jacocoTestReport bootJar --no-daemon` 100% 통과(Checkstyle 0건) 및 로컬 PostgreSQL 18 + Redis `prod` 프로파일 실 API 스모크 검증 후 `FEATURES.md` 갱신.

### [PM]

- [ ] `TASK-P12-PM-02` Phase 12 최종 검수(F1~F12 마스터 로드맵 완결), `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - **Phase**: Phase 12 | **담당**: PM | **우선순위**: P1
  - **목표**: `TASK-P12-DEV-01`~`DEV-03`, `TASK-P12-QA-01` 완료 산출물과 명세-구현 정합성(64개 API, 33개 `ErrorCode`)을 최종 검수하고, `API_SPEC.md`·`README.md`·`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*` 최종 동기화로 F1~F12 전체 확장 로드맵을 마감한다.

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P12-PM-01` Phase 12(`F9` 낱알식별 · `F11` 이메일 비밀번호 찾기/재설정 · `F5` 처방전 OCR 초안) `SRS.md`/`API_SPEC.md` v1.8.0 개정, WBS 할당 및 프론트엔드 문서 동기화 (완료일: 2026-11-19)
  - 핵심 결과: Phase 11 최종 검수본을 `main`/`origin/main`(`da1ad64`)에 최신 동기화하고, Phase 12(식약처 낱알 식별 검색, 이메일 비밀번호 찾기·재설정, 처방전·약봉투 OCR 초안 생성 — DB 스키마 무변경, `Mock`/Real 어댑터 분리)를 `SRS.md`/`API_SPEC.md` v1.8.0(64개 API, 33개 `ErrorCode`)에 확정 반영한 뒤 WBS 5건(`DEV-01~03`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 3종 동기화를 완료함.
  - 검증 범위: 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_12.md` 보관·`Recent Completions` 5건 제한 및 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_12.md](archive/TASKS_PHASE_12.md)

- [x] `TASK-P11-PM-02` Phase 11 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화 (완료일: 2026-11-19)
  - 핵심 결과: `TASK-P11-DEV-01`~`DEV-02` 및 `TASK-P11-QA-01` 완료 산출물과 명세-구현 정합성(60개 API, 30개 표준 `ErrorCode`, 진료 요약 리포트·스트릭/취약 시간대 인사이트·CSV/JSON 백업 내보내기)을 최종 검수하고, `API_SPEC.md`·`FEATURES.md`·`README.md` 릴리스 반영 및 `front/.md/docs/*` 3종 최종 동기화를 완료함.
  - 검증 범위: `.\gradlew.bat check --no-daemon` 전체 70개 클래스 / 315개 테스트 통과·Checkstyle 0건 재확인 및 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·`TASKS_PHASE_11.md` 5건 보관·`Recent Completions` 5건 제한·제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_11.md](archive/TASKS_PHASE_11.md)

- [x] `TASK-P11-QA-01` Phase 11 진료 요약 리포트·스트릭/취약 시간대 인사이트·CSV/JSON 백업 내보내기 통합 E2E QA 검증 (완료일: 2026-11-19)
  - 핵심 결과: 독립 QA E2E 테스트 `Phase11QaEndToEndVerificationTest`(3개 교차 도메인 시나리오: `F4` `days=0/1/365` 경계·비활성 약물 제외·이상반응 50건 상한 절삭·`PENDING` 공유자 `403`, `F10` `America/New_York` 기본 30일·오늘 100% 달성 포함 스트릭·동률 시 `missedCount` 우선·`OTHER` 슬롯·366일 초과 `400`, `F12` `bom=false` 바이트·수식 주입 6종+RFC 4180 복합 이스케이프·366일 통과/367일 `400`·대문자 `JSON`·`checkedByUser=null` 무결성)를 신설하고 `FEATURES.md`를 갱신함(`src/main/` 무변경).
  - 검증 범위: `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` 전체 70개 클래스 / 315개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `92.18%`), 로컬 PostgreSQL 18 + Redis `prod` 프로파일 실 API(`F4`/`F10`/`F12` CSV BOM·Injection·JSON) 라이브 스모크 검증 완료.
  - 원문 링크: [TASKS_PHASE_11.md](archive/TASKS_PHASE_11.md)

- [x] `TASK-P11-DEV-02` `F10` 복약 스트릭·취약 시간대 인사이트 API (`GET .../statistics/insights`) 및 `F12` 복약 이력 CSV/JSON 백업 내보내기 API (`GET .../intake-logs/export`) 구현 (완료일: 2026-11-19)
  - 핵심 결과: `IntakeStatisticsService`/`IntakeStatisticsController`에 `GET /api/v1/profiles/{profileId}/statistics/insights`(사용자 `timezone` 기준 기본 최근 30일·최대 365일, 오늘 진행 중 미완료 어제 역산/오늘 100% 완료 오늘 포함 스트릭, `MORNING`~`OTHER` 슬롯별 순응도·누락률 및 동률 시 `missedCount` 우선 `weakestTimeSlot`)를 확장하고, `IntakeExportService`/`IntakeExportController`로 `GET /api/v1/profiles/{profileId}/intake-logs/export`(`startDate <= endDate`·최대 366일, `csv` UTF-8 BOM + 수식 주입 6종 선두 `'` 방어 + RFC 4180 이스케이프, `json` `ApiResponse<IntakeExportResponse>`, `includePrn` 필터, N+1 방지 `JOIN FETCH`)를 구현함.
  - 검증 범위: `IntakeStatisticsServiceTest`, `IntakeExportServiceTest`, `Phase11ReportInsightsExportIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 69개 클래스 / 312개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `92.16%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_11.md](archive/TASKS_PHASE_11.md)

- [x] `TASK-P11-DEV-01` `F4` 병원·약국 제출용 통합 복약 요약 리포트 API (`GET /api/v1/profiles/{profileId}/reports/medical-summary`) 구현 (완료일: 2026-11-19)
  - 핵심 결과: `com.phillog.domain.report`(`MedicalReportController`, `MedicalReportService`, `MedicalSummaryReportResponse`) 및 `SymptomLogRepository.findRecentWithMedicationByProfileIdAndOccurredAtRange`를 신설하여 DB 스키마 무변경으로 대상자 기본 정보(만 나이·임부/수유부·알레르기 메모), 활성 약물(주성분·스케줄 요약·`daysRemaining`·개별 `warnings`), 양방향 교차 DUR 경고 중복 제거(`DANGER` 우선 정렬·`consultationNotice`), 기간별 정기 순응도·PRN 요약·최근 이상반응(최대 50건)을 N+1 없이 단일 응답으로 집계 반환하도록 구현함.
  - 검증 범위: `MedicalReportServiceTest`, `Phase11ReportInsightsExportIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 69개 클래스 / 312개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `92.16%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_11.md](archive/TASKS_PHASE_11.md)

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
- [Phase 12 완료 보관 기록 (TASKS_PHASE_12.md)](archive/TASKS_PHASE_12.md)
