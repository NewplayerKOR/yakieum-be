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

- [x] `TASK-P12-QA-01` Phase 12 낱알식별·이메일 비밀번호 재설정·처방전 OCR 초안 통합 E2E QA 검증
  - **Phase**: Phase 12
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `TASK-P12-DEV-01`~`DEV-03` 구현물을 `SRS.md`/`API_SPEC.md` v1.8.0 계약과 대조하고 독립 E2E 통합 테스트·전체 회귀·실서버 스모크 검증 완료 후 `FEATURES.md`를 갱신한다.
  - **완료 기준 (DoD)**:
    - `Phase12QaEndToEndVerificationTest` 신설: `F9` 낱알식별 경계·캐시·`502`, `F11` 계정 열거 방지·1회용 재사용 차단·구 Access Token 즉시 `401`·Rate Limit `429`, `F5` 이미지 MIME/용량 검증·DUR 자동 점검·RBAC 검증.
    - `./gradlew clean check jacocoTestReport bootJar --no-daemon` 100% 통과(Checkstyle 0건) 및 로컬 PostgreSQL 18 + Redis `prod` 프로파일 실 API 스모크 검증 후 `FEATURES.md` 갱신.
  - **실제 결과**:
    - `src/test/java/com/phillog/domain/phase12/Phase12QaEndToEndVerificationTest.java` 신설(3개 교차 E2E 시나리오: `QA-E2E-1` `F9` 미인증 `401`·공백/페이지 경계 `400`·`size=50` 페이징·Redis 정규화 키 캐시 Hit·외부 장애 `502`, `QA-E2E-2` `F11` 이메일 형식 `400`·미가입/소셜 계정 열거 방지 `200`·짧은 비밀번호 토큰 미소비·1회용 토큰 재사용 `400`·구 Access Token 즉시 `401`·구 비밀번호 로그인 `401`/신규 `200`·IP Rate Limit `429` 헤더, `QA-E2E-3` `F5` MIME 3종 및 파라미터 포함 JPEG·빈 파일/PDF/`10MB+1B` `400 OCR_INVALID_IMAGE`·기존 약물 병용금기 DUR `DANGER` 자동 충돌·외부 `502 OCR_EXTERNAL_API_ERROR`·`OWNER`/`EDITOR`/`VIEWER`/`PENDING`/제3자 RBAC).
    - `.md/root/FEATURES.md` 기능 카탈로그(`ErrorCode` 33종 갱신, `F9`·`F11`·`F5` 3행 신설) 및 Changelog 갱신, `TASKS.md`·`TASKS_PHASE_12.md` 완료 반영.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` `BUILD SUCCESSFUL`: 전체 `75개 클래스 / 337개 테스트` 100% 통과(failures=0, errors=0, skipped=0), Checkstyle `0건`, JaCoCo `INSTRUCTION 91.28%` / `LINE 90.32%` / `BRANCH 70.77%` / `METHOD 92.41%` / `CLASS 98.22%`.
    - 로컬 PostgreSQL 18.7 + Redis 7 `prod` 프로파일(`ddl-auto: validate`, `phill-log-back-0.0.1-SNAPSHOT.jar`, 포트 `18084`) 실 API 라이브 스모크 100% 통과: `/actuator/health` `UP`, `F9` 조건 누락 `400`·정상 `200`·실제 Redis `drug:identify:*` 저장 확인, `F11` 미가입/임시 계정 `200`·실제 Redis `auth:password-reset:*` 소비 `200`·재사용 `400`·구 Access Token `401`·새 비밀번호 로그인 `200`, `F5` PNG 멀티파트 `200`(`MOCK`, `items=1`, `durChecked=1`)·비허용 `text/plain` `400 OCR_INVALID_IMAGE`, 임시 회원 탈퇴 완료(PostgreSQL 잔여 임시 유저 `0`건).
    - `src/main/` 제품 소스 코드 무변경(`git diff --name-only src/main/` 0건) 및 수정 파일 전체 UTF-8(No BOM)·CJK/치환문자 0건 확인.
  - **미실행 사항**: 없음.

- [x] `TASK-P12-PM-02` Phase 12 최종 검수(F1~F12 마스터 로드맵 완결), `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - **Phase**: Phase 12
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**: `TASK-P12-DEV-01`~`DEV-03`, `TASK-P12-QA-01` 완료 산출물과 명세-구현 정합성(64개 API, 33개 `ErrorCode`)을 최종 검수하고, `API_SPEC.md`·`README.md`·`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*` 최종 동기화로 F1~F12 전체 확장 로드맵을 마감한다.
  - **완료 기준 (DoD)**:
    - Phase 12 신규 컨트롤러 3종(`PillIdentificationController`, `PasswordResetController`, `MedicationOcrController`), 응답 DTO 및 `ErrorCode` 33종이 `SRS.md`/`API_SPEC.md` v1.8.0 계약과 100% 일치함을 검수하고 `.\gradlew.bat check --no-daemon` 전수 통과(`75개 클래스 / 337개 테스트`, Checkstyle 0건)를 재확인한다.
    - `API_SPEC.md`, `README.md`, `FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_12.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`를 최종 구현 완료 상태(64개 API, 33개 `ErrorCode`, `OPEN_BACKLOG=0`, `RECENT=5`)로 동기화한다.
    - 모든 수정 문서의 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성 및 `src/main/java` 무변경을 확인한다.
  - **실제 결과**:
    - Phase 12 구현 컨트롤러·DTO·`ErrorCode`(33종) 명세 대조 및 `.\gradlew.bat check --no-daemon` 재실행 완료(`75개 클래스 / 337개 테스트 통과`, failures=0, errors=0, skipped=0, Checkstyle 0건).
    - `back/.md/docs/API_SPEC.md`, `back/README.md`, `back/.md/root/{FEATURES,TASKS}.md`, `back/.md/root/archive/TASKS_PHASE_12.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 8개 문서 최종 릴리스 반영 완료(`OPEN_BACKLOG=0`, `RECENT=5`, F1~F12 마스터 로드맵 전 단계 완료).
  - **검증 범위 및 증거**:
    - `.\gradlew.bat check --no-daemon` `BUILD SUCCESSFUL` (`CLASSES=75 TESTS=337 FAILURES=0 ERRORS=0 SKIPPED=0`).
    - 자동 검증 스크립트로 수정 문서 8종 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `OPEN_BACKLOG=0`/`RECENT=5`·`src/main/` 무변경 확인 완료.
  - **미실행 사항**: 없음.
