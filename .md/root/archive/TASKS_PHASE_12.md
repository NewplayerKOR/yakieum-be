# TASKS_PHASE_12.md - Phase 12 완료 작업 원문 보관

- **대상 Phase**: Phase 12 (외부 연동 & 계정 복구 확장: F9 식약처 낱알 식별 검색, F11 이메일 비밀번호 찾기·재설정, F5 처방전·약봉투 OCR 초안 생성)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P12-PM-01` Phase 12(`F9` 낱알식별 · `F11` 이메일 비밀번호 찾기/재설정 · `F5` 처방전 OCR 초안) `SRS.md`/`API_SPEC.md` v1.8.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 12
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**:
    1. Phase 11 최종 검수본(`TASK-P11-PM-02`)을 `main`/`origin/main`(`da1ad64`)에 최신 동기화한다.
    2. 마스터 로드맵 최종 단계인 Phase 12(`F9` 식약처 낱알 식별 검색, `F11` 이메일 비밀번호 찾기·재설정, `F5` 처방전·약봉투 OCR 초안 생성 — DB 스키마 무변경, `Mock`/Real 어댑터 분리)의 도메인 규칙 및 REST API 계약을 `SRS.md` v1.8.0 및 `API_SPEC.md` v1.8.0(64개 엔드포인트, 33개 표준 `ErrorCode`)에 확정 반영한다.
    3. `TASKS.md`에 Phase 12 실행 WBS 5건(`TASK-P12-DEV-01`~`DEV-03`, `TASK-P12-QA-01`, `TASK-P12-PM-02`)을 등록하고 `front/.md/docs/*` 전달 문서 3종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`)을 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v1.8.0(`5.14`절) 및 `API_SPEC.md` v1.8.0(`14.1`~`14.4`절, 총 64개 API·33개 `ErrorCode`)에 Phase 12 4개 엔드포인트 계약, `Mock`/Real 어댑터 분리, 계정 열거 방지, 개인정보 메모리 무저장 원칙이 명시된다.
    - `TASKS.md` Backlog에 Phase 12 DEV/QA/PM 작업 5건이 등록되고 `Recent Completions` 최대 5건 규칙이 유지된다.
    - `front/.md/docs/*` 3종이 최신 계약과 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `back` `main`/`origin/main`을 `da1ad64`로 최신 동기화 완료.
    - `SRS.md` v1.8.0, `API_SPEC.md` v1.8.0, `README.md`, `TASKS.md`, `archive/TASKS_PHASE_12.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 개정·동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정 문서 전체 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=5`·제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음 (구현·검증은 `TASK-P12-DEV-01`~`DEV-03` 및 `TASK-P12-QA-01`에서 수행).

- [x] `TASK-P12-DEV-01` `ErrorCode` 3종 확장(총 33종) 및 `F9` 식약처 낱알 식별 검색(`GET /api/v1/drugs/identify`) 구현
  - **Phase**: Phase 12
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `SRS.md` v1.8.0(`5.14` 1~2절) 및 `API_SPEC.md` v1.8.0(`1.3`, `14.1`절) 계약에 따라 표준 에러 코드 3종을 추가하고 낱알 식별 검색 API를 구현한다(DB 스키마 무변경).
  - **완료 기준 (DoD)**:
    - `ErrorCode` 3종(`AUTH_PASSWORD_RESET_TOKEN_INVALID`, `OCR_INVALID_IMAGE`, `OCR_EXTERNAL_API_ERROR` — 총 33종) 추가 및 `GlobalExceptionHandlerTest` 갱신.
    - `PillIdentificationClient`, `MfdsPillIdentificationClient`, `MockPillIdentificationClient` 어댑터 분리 및 `GET /api/v1/drugs/identify` (조건 최소 1개 필수, `size` 최대 50, Redis 6시간 Fail-Open 캐싱, 외부 장애 `502 DRUG_EXTERNAL_API_ERROR`) 구현.
    - 단위/통합 테스트 작성 및 `./gradlew clean check` 100% 통과(Checkstyle 0건).
  - **실제 결과**:
    - `ErrorCode`(33종), `GlobalExceptionHandler`(`MaxUploadSizeExceededException` → `400 OCR_INVALID_IMAGE`, `MissingServletRequestPartException` 처리), `MfdsPillIdentificationProperties`, `PillIdentifyItemResponse`, `PillIdentificationClient`, `MockPillIdentificationClient`, `MfdsPillIdentificationClient`, `PillIdentificationCacheService`, `PillIdentificationService`, `PillIdentificationController`를 구현하고 `DrugConfig`·`application.yaml`을 갱신함.
  - **검증 범위 및 증거**:
    - `GlobalExceptionHandlerTest`, `PillIdentificationServiceTest`, `Phase12ExternalIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 74개 클래스 / 334개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.38%`, UTF-8 무결성 확인).
  - **미실행 사항**: 없음 (실서버 라이브 스모크는 `TASK-P12-QA-01`에서 수행).

- [x] `TASK-P12-DEV-02` `F11` 이메일 기반 비밀번호 찾기·재설정(`POST /api/v1/auth/password-reset/request`, `confirm`) 구현
  - **Phase**: Phase 12
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `SRS.md` v1.8.0(`5.14` 3절) 및 `API_SPEC.md` v1.8.0(`14.2`~`14.3`절) 계약에 따라 안전한 이메일 비밀번호 재설정 플로우를 구현한다.
  - **완료 기준 (DoD)**:
    - `PasswordResetMailSender`, `MockPasswordResetMailSender`, `SmtpPasswordResetMailSender` 어댑터 분리 구현.
    - `POST /api/v1/auth/password-reset/request`: 계정 열거 방지 동일 `200 OK`, `LOCAL` 회원만 `SecureRandom` 1회용 토큰 Redis(`auth:password-reset:{token}`, TTL 15분) 저장·발송, IP별 `RateLimitFilter`(`429`) 적용.
    - `POST /api/v1/auth/password-reset/confirm`: 미존재/만료/재사용 `400 AUTH_PASSWORD_RESET_TOKEN_INVALID`, `BCrypt` 해시 갱신 + 원자적 토큰 삭제 + `RefreshTokenRevokeEvent`(`AFTER_COMMIT`)로 구 Access Token 즉시 `401` 차단.
  - **실제 결과**:
    - `build.gradle.kts`(`spring-boot-starter-mail`), `PasswordResetProperties`, `PasswordResetRequest`, `PasswordResetConfirmRequest`, `PasswordResetTokenRepository`, `RedisPasswordResetTokenRepository`, `PasswordResetMailSender`, `MockPasswordResetMailSender`, `SmtpPasswordResetMailSender`, `PasswordResetService`, `PasswordResetController`를 구현하고 `SecurityConfig`, `RateLimitProperties`, `RateLimitFilter`, `application.yaml`을 확장함.
  - **검증 범위 및 증거**:
    - `PasswordResetServiceTest`, `Phase12ExternalIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 74개 클래스 / 334개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.38%`, UTF-8 무결성 확인).
  - **미실행 사항**: 없음 (실서버 라이브 스모크는 `TASK-P12-QA-01`에서 수행).

- [x] `TASK-P12-DEV-03` `F5` 처방전·약봉투 OCR 초안 생성(`POST /api/v1/profiles/{profileId}/medications/ocr-draft`) 구현
  - **Phase**: Phase 12
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `SRS.md` v1.8.0(`5.14` 4절) 및 `API_SPEC.md` v1.8.0(`14.4`절) 계약에 따라 처방전·약봉투 이미지 OCR 초안 생성 및 식약처 매칭·DUR 자동 사전 점검 API를 구현한다.
  - **완료 기준 (DoD)**:
    - `PrescriptionOcrClient`, `MockPrescriptionOcrClient`, `ExternalVisionOcrClient`(외부 장애 `502 OCR_EXTERNAL_API_ERROR`) 어댑터 분리 구현.
    - `POST /api/v1/profiles/{profileId}/medications/ocr-draft`(`EDITOR` 이상, `image/jpeg`·`image/png`·`image/webp` 및 `10MB` 초과/빈 파일 `400 OCR_INVALID_IMAGE`, 디스크/DB 무저장 메모리 처리).
    - `DrugService` 매칭(`matchedDrug`) + `MedicationService.checkDurSafety`(`durCheck`) 자동 실행 및 `VIEWER` `403` 차단 테스트 통과.
  - **실제 결과**:
    - `PrescriptionOcrProperties`, `OcrExtractedMedication`, `OcrExtractionResult`, `OcrMatchedDrugResponse`, `PrescriptionOcrDraftItemResponse`, `PrescriptionOcrDraftResponse`, `PrescriptionOcrClient`, `MockPrescriptionOcrClient`, `ExternalVisionOcrClient`, `MedicationOcrService`, `MedicationOcrController`를 구현하고 `SecurityConfig`·`application.yaml`(`spring.servlet.multipart` 12MB/15MB, `phillog.ocr.*`)을 갱신함.
  - **검증 범위 및 증거**:
    - `MedicationOcrServiceTest`, `Phase12ExternalIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 74개 클래스 / 334개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.38%`, UTF-8 무결성 확인).
  - **미실행 사항**: 없음 (실서버 라이브 스모크는 `TASK-P12-QA-01`에서 수행).
