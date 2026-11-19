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

(현재 대기 중인 DEV 작업 없음)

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

- [x] `TASK-P12-DEV-03` `F5` 처방전·약봉투 OCR 초안 생성 API (`POST /api/v1/profiles/{profileId}/medications/ocr-draft`) 구현 (완료일: 2026-11-19)
  - 핵심 결과: `PrescriptionOcrClient`(`MockPrescriptionOcrClient` 기본 / `ExternalVisionOcrClient` 실연동·`502 OCR_EXTERNAL_API_ERROR`), `MedicationOcrService`, `MedicationOcrController`를 신설하여 `EDITOR` 이상 권한자 대상 `image/jpeg`·`image/png`·`image/webp` 및 `10MB` 제한 검증(`400 OCR_INVALID_IMAGE`), 디스크/DB 무저장 메모리 분석, `DrugService` 식약처 매칭(`matchedDrug`) 및 `MedicationService.checkDurSafety`(`durCheck`) 자동 실행을 구현함.
  - 검증 범위: `MedicationOcrServiceTest`, `Phase12ExternalIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 74개 클래스 / 334개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.38%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_12.md](archive/TASKS_PHASE_12.md)

- [x] `TASK-P12-DEV-02` `F11` 이메일 기반 비밀번호 찾기·재설정 API (`POST /api/v1/auth/password-reset/request`, `confirm`) 구현 (완료일: 2026-11-19)
  - 핵심 결과: `PasswordResetMailSender`(`Mock`/`SMTP`), `RedisPasswordResetTokenRepository`(`auth:password-reset:{token}`, TTL 15분, 원자적 1회 소비), `PasswordResetService`, `PasswordResetController`를 신설하고 `SecurityConfig`·`RateLimitFilter`를 확장하여 계정 열거 방지 동일 `200 OK`, IP별 `429`, 1회용 토큰 재사용 차단(`400 AUTH_PASSWORD_RESET_TOKEN_INVALID`), `BCrypt` 갱신 및 `RefreshTokenRevokeEvent`(`AFTER_COMMIT`) 기반 구 Access Token 즉시 `401` 차단을 구현함.
  - 검증 범위: `PasswordResetServiceTest`, `Phase12ExternalIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 74개 클래스 / 334개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.38%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_12.md](archive/TASKS_PHASE_12.md)

- [x] `TASK-P12-DEV-01` `ErrorCode` 3종 확장(총 33종) 및 `F9` 식약처 낱알 식별 검색 API (`GET /api/v1/drugs/identify`) 구현 (완료일: 2026-11-19)
  - 핵심 결과: `ErrorCode` 3종(`AUTH_PASSWORD_RESET_TOKEN_INVALID`, `OCR_INVALID_IMAGE`, `OCR_EXTERNAL_API_ERROR` — 총 33종) 및 `GlobalExceptionHandler`(`MaxUploadSizeExceededException` → `400 OCR_INVALID_IMAGE`)을 확장하고, `PillIdentificationClient`(`Mock`/`Mfds` 어댑터 분리), `PillIdentificationCacheService`(Redis 6시간 Fail-Open), `PillIdentificationService`, `PillIdentificationController`로 `GET /api/v1/drugs/identify`(조건 누락 `400`, `size` 최대 50, 외부 장애 `502`)를 구현함.
  - 검증 범위: `GlobalExceptionHandlerTest`, `PillIdentificationServiceTest`, `Phase12ExternalIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 74개 클래스 / 334개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.38%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_12.md](archive/TASKS_PHASE_12.md)

- [x] `TASK-P12-PM-01` Phase 12(`F9` 낱알식별 · `F11` 이메일 비밀번호 찾기/재설정 · `F5` 처방전 OCR 초안) `SRS.md`/`API_SPEC.md` v1.8.0 개정, WBS 할당 및 프론트엔드 문서 동기화 (완료일: 2026-11-19)
  - 핵심 결과: Phase 11 최종 검수본을 `main`/`origin/main`(`da1ad64`)에 최신 동기화하고, Phase 12(식약처 낱알 식별 검색, 이메일 비밀번호 찾기·재설정, 처방전·약봉투 OCR 초안 생성 — DB 스키마 무변경, `Mock`/Real 어댑터 분리)를 `SRS.md`/`API_SPEC.md` v1.8.0(64개 API, 33개 `ErrorCode`)에 확정 반영한 뒤 WBS 5건(`DEV-01~03`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 3종 동기화를 완료함.
  - 검증 범위: 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_12.md` 보관·`Recent Completions` 5건 제한 및 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_12.md](archive/TASKS_PHASE_12.md)

- [x] `TASK-P11-PM-02` Phase 11 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화 (완료일: 2026-11-19)
  - 핵심 결과: `TASK-P11-DEV-01`~`DEV-02` 및 `TASK-P11-QA-01` 완료 산출물과 명세-구현 정합성(60개 API, 30개 표준 `ErrorCode`, 진료 요약 리포트·스트릭/취약 시간대 인사이트·CSV/JSON 백업 내보내기)을 최종 검수하고, `API_SPEC.md`·`FEATURES.md`·`README.md` 릴리스 반영 및 `front/.md/docs/*` 3종 최종 동기화를 완료함.
  - 검증 범위: `.\gradlew.bat check --no-daemon` 전체 70개 클래스 / 315개 테스트 통과·Checkstyle 0건 재확인 및 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·`TASKS_PHASE_11.md` 5건 보관·`Recent Completions` 5건 제한·제품 소스 코드 무변경 확인 완료.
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
