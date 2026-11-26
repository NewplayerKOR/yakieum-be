# TASKS_PHASE_18.md - Phase 18 완료 작업 원문 보관

- **대상 Phase**: Phase 18 (운영 Mail Sender 하드닝 — SMTP 타임아웃·HTML/Text 멀티파트·Resend 기준 가이드 및 Cloudflare R2 프로필 이미지 업로드 — Flyway `V6`·AWS SDK v2 R2 어댑터·EXIF 제거·`AFTER_COMMIT` 정리)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P18-PM-01` Phase 18 운영 Mail Sender 하드닝 및 Cloudflare R2 프로필 이미지 업로드 `SRS.md`/`API_SPEC.md` v2.2.0 개정, Phase 18 WBS 할당 및 프론트엔드 계약 문서 동기화
  - **Phase**: Phase 18
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-26
  - **목표**:
    1. 사용자 승인 계획(Phase 18/20 독립 분리, Resend SMTP 기준 + Brevo/Gmail 호환, Cloudflare R2 `https://media.ttagyulab.com` 커스텀 도메인)에 따라 `SRS.md` v2.2.0(`5.19`절·ERD `PROFILES` 이미지 컬럼) 및 `API_SPEC.md` v2.2.0(`5.7`절 `POST`/`DELETE /api/v1/profiles/{profileId}/image`, `profileImageUrl` DTO 전파, 신규 `ErrorCode` 2종 `PROFILE_IMAGE_INVALID`·`STORAGE_UPLOAD_FAILED`, 합계 70개 API·35개 `ErrorCode`)을 확정 개정한다.
    2. `TASKS.md` Backlog에 Phase 18 실행 WBS 4건(`TASK-P18-DEV-01`, `TASK-P18-DEV-02`, `TASK-P18-QA-01`, `TASK-P18-PM-02`)을 추가 등록하고 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`를 v2.2.0으로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v2.2.0(`5.19`절) 및 `API_SPEC.md` v2.2.0(70개 API·35개 `ErrorCode`)에 Mail Sender 하드닝 및 Cloudflare R2 프로필 이미지 계약이 반영된다.
    - `TASKS.md` Backlog에 기존 Phase 17 4건을 보존하면서 Phase 18 4건이 추가 등록(`OPEN_BACKLOG=8`)되고, `Recent Completions` 최대 5건 및 `TASKS_PHASE_18.md` 보관 링크가 유지된다.
    - `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`가 v2.2.0으로 동기화되고 모든 수정 문서가 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `SRS.md` v2.2.0(`5.19`절 및 ERD `PROFILES` 컬럼 반영), `API_SPEC.md` v2.2.0(`5.7`절, 70개 엔드포인트·35개 `ErrorCode`), `TASKS.md`(Phase 18 WBS 4건 추가·최근 완료 5건 유지·Phase 18 아카이브 연결), `archive/TASKS_PHASE_18.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md` 동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정·신설 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=8`·`src/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (구현·테스트·실기동 검증은 `TASK-P18-DEV-01`~`DEV-02` 및 `TASK-P18-QA-01`에서 수행).

- [x] `TASK-P18-DEV-01` 운영 Mail Sender 하드닝 — SMTP 타임아웃, HTML+Plain-Text 멀티파트 템플릿, 발신자 표시명, 기본 URL 교정, 실패 시 토큰 정리 및 Resend 기준 배포 가이드
  - **Phase**: Phase 18
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-26
  - **목표**:
    1. `application.yaml` 및 `.env.prod.example`에 `spring.mail` 연결·읽기·쓰기 타임아웃(5,000ms)·STARTTLS 필수 설정을 추가하고, `yakieum.password-reset.reset-url-base` 기본값을 `http://localhost:5173/reset-password`로 교정하며 `mail-from-name`(기본 `"약이음"`)을 추가한다.
    2. `SmtpPasswordResetMailSender`를 `MimeMessage` + `MimeMessageHelper` UTF-8 HTML+Plain-Text 멀티파트(`HtmlUtils.htmlEscape` 적용, `"약이음 <no-reply@...>"` 발신자 표시명, 수신자 마스킹 오류 로그)로 고도화하고 기동 시 설정 정합성을 점검한다.
    3. `PasswordResetService`에서 메일 발송 실패 시 Redis에 저장된 미전송 1회용 토큰을 즉시 삭제(고아 토큰 정리)하며 계정 열거 방지 응답 정책을 유지한다.
    4. `.md/docs/DEPLOYMENT_GUIDE.md`에 Step 12(Resend SMTP + `ttagyulab.com` Cloudflare DNS SPF/DKIM 기준, Brevo/Gmail 호환 설정 및 실발송 검증)를 추가한다.
  - **완료 기준 (DoD)**:
    - `SmtpPasswordResetMailSenderTest`(HTML+Text 멀티파트, XSS 이스케이프, 발신자 표시명, 미구성 예외) 및 `PasswordResetServiceTest`(메일 실패 시 Redis 토큰 정리) 통과.
    - `.env.prod.example`·`DEPLOYMENT_GUIDE.md` 시크릿 값 미노출 및 UTF-8(No BOM)·`CJK=0` 확인.
    - `.\gradlew.bat check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).
  - **실제 결과**:
    - `PasswordResetProperties`에 `mailFromName`(기본 `"약이음"`)을 추가하고 `DEFAULT_RESET_URL_BASE`를 `http://localhost:5173/reset-password`로 교정함.
    - `SmtpPasswordResetMailSender`를 `MimeMessage` + `MimeMessageHelper` UTF-8 HTML+Plain-Text 멀티파트(`HtmlUtils.htmlEscape` 적용, `"약이음 <no-reply@...>"` 발신자 표시명, 수신자 이메일 마스킹 오류 로그) 및 기동 시점 `@PostConstruct validateConfiguration()`(Fail-Fast 검증)으로 고도화함.
    - `PasswordResetTokenRepository` / `RedisPasswordResetTokenRepository`에 `delete(String token)`을 추가하고 `PasswordResetService.requestPasswordReset`에서 메일 발송 실패 시 고아 토큰을 즉시 정리하면서 계정 열거 방지 응답(`200 OK`·예외 미전파)을 유지함.
    - `application.yaml`(`spring.mail` 5,000ms 3종 타임아웃·STARTTLS 필수·`management.health.mail.enabled=false` — 빈 `spring.mail.host` 미지정), `.env.example`, `.env.prod.example`, `.md/docs/DEPLOYMENT_GUIDE.md` Step 12(Resend + Cloudflare DNS SPF/DKIM, Brevo/Gmail 비교표, 실발송 검증)를 갱신함.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean compileJava compileTestJava checkstyleMain checkstyleTest --no-daemon` 및 `.\gradlew.bat test --rerun jacocoTestReport --rerun bootJar --rerun --no-daemon` 통과: Checkstyle(`main`/`test`) 0건, JUnit **95개 클래스 / 421개 테스트 100% 통과**(`SmtpPasswordResetMailSenderTest`, `PasswordResetServiceTest`, `RedisPasswordResetTokenRepositoryTest` 등 포함), JaCoCo Line `91.41%` / Instruction `92.59%`, `bootJar`(`94.7 MB`), 전체 변경 파일 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료.
  - **미실행 사항**: 운영 Resend 실발송 E2E 및 로컬 PostgreSQL `prod` 실기동 스모크는 `TASK-P18-QA-01`에서 수행.

- [x] `TASK-P18-DEV-02` Cloudflare R2 Storage 도입 및 프로필 아바타 이미지 업로드·교체·삭제(`POST`/`DELETE /api/v1/profiles/{profileId}/image`)·Flyway `V6`·탈퇴 연쇄 정리 구현
  - **Phase**: Phase 18
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-26
  - **목표**:
    1. `build.gradle.kts`에 `software.amazon.awssdk:s3` + `url-connection-client`(Netty 제외)를 추가하고 `V6__phase18_profile_image.sql`(`profiles.profile_image_key`, `profile_image_url` nullable)을 작성한다.
    2. `global/storage`에 `R2StorageProperties`, `ObjectStorageClient`, `CloudflareR2StorageClient`(`endpointOverride`, `region("auto")`, `chunkedEncodingEnabled(false)`, `pathStyleAccessEnabled(true)`, `RequestChecksumCalculation.WHEN_REQUIRED`, `ResponseChecksumValidation.WHEN_REQUIRED`, `Cache-Control: public, max-age=31536000, immutable`), `MockObjectStorageClient`, `StorageObjectDeleteEvent`(`AFTER_COMMIT`)을 구현한다.
    3. `ProfileImageProcessor`(순수 Java `ImageIO`: 5MB 이하, JPEG/PNG/WebP 매직 바이트 검증, JPEG/PNG 최대 `512×512`px 축소·재인코딩으로 EXIF GPS 제거), `ErrorCode` 2종(`PROFILE_IMAGE_INVALID`, `STORAGE_UPLOAD_FAILED`), `POST`/`DELETE /api/v1/profiles/{profileId}/image`(`EDITOR` 이상, 계정별 분당 10회 Rate Limit), DTO 3종(`ProfileDetailResponse`, `ProfileSummaryResponse`, `DashboardProfileSummaryResponse`) `profileImageUrl` 전파 및 `ProfileService.deleteProfile`·`UserService.withdrawMe` `AFTER_COMMIT` R2 객체 연쇄 정리를 구현한다.
    4. `.env.prod.example` 및 `.md/docs/DEPLOYMENT_GUIDE.md` Step 13(Cloudflare R2 버킷 `yakieum-media`, 커스텀 도메인 `https://media.ttagyulab.com`, API 토큰 등록)을 갱신한다.
  - **완료 기준 (DoD)**:
    - `ProfileImageProcessorTest`, `CloudflareR2StorageClientTest`, `ProfileImageIntegrationTest`(업로드·교체 시 이전 키 `AFTER_COMMIT` 삭제, DB 롤백 보상 삭제, 프로필 삭제·회원탈퇴 연쇄 R2 정리, `VIEWER` 403·비허용 파일 400·Rate Limit 429) 통과.
    - `.\gradlew.bat check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).
  - **실제 결과**:
    - `build.gradle.kts`에 AWS SDK v2 BOM `2.32.32`, `s3`(Netty/Apache 제외), `url-connection-client`를 추가하고, `src/main/resources/db/migration/V6__phase18_profile_image.sql`을 신설함.
    - `global/storage` 패키지(`R2StorageProperties`, `StorageConfig`, `ObjectStorageClient`, `CloudflareR2StorageClient`, `MockObjectStorageClient`, `StorageObjectDeleteEvent`, `StorageObjectDeleteEventListener`)를 구현해 R2 호환 체크섬·불변 `Cache-Control`·`@PreDestroy` 자원 정리·`AFTER_COMMIT` 키별 격리 삭제를 적용함.
    - `Profile` 엔티티 컬럼·메서드, `ErrorCode` 2종(`PROFILE_IMAGE_INVALID` 400, `STORAGE_UPLOAD_FAILED` 502; 총 35개), `GlobalExceptionHandler` 경로별 `MaxUploadSizeExceededException` 매핑, `ProfileImageProcessor`(5MB·매직 바이트·디컴프레션 밤 방어·`512×512`px 비율 축소·EXIF 제거·알파 PNG 보존), `ProfileImageService`(트랜잭션 외부 R2 업로드·`TransactionTemplate` DB 갱신·롤백 단 1회 보상 삭제·`AFTER_COMMIT` 이전 키 삭제·멱등 삭제), `ProfileController`(`POST`/`DELETE /api/v1/profiles/{profileId}/image`), DTO 3종(`ProfileDetailResponse`, `ProfileSummaryResponse`, `DashboardProfileSummaryResponse`) 전파, `ProfileService.deleteProfile`·`UserService.withdrawMe` `AFTER_COMMIT` 연쇄 정리, `RateLimitProperties`/`RateLimitFilter` 계정별 분당 10회 제한, `application.yaml`·`.env*`·`DEPLOYMENT_GUIDE.md` Step 13을 구현함.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean compileJava compileTestJava checkstyleMain checkstyleTest --no-daemon` 및 `.\gradlew.bat test --rerun jacocoTestReport --rerun bootJar --rerun --no-daemon` 통과: Checkstyle(`main`/`test`) 0건, JUnit **95개 클래스 / 421개 테스트 100% 통과**(`ProfileImageProcessorTest`, `CloudflareR2StorageClientTest`, `ProfileImageServiceTest`, `ProfileImageIntegrationTest`, `ProfileControllerTest`, `DashboardControllerTest`, `GlobalExceptionHandlerTest`, `Phase09SecurityHardeningIntegrationTest` 포함), JaCoCo Line `91.41%` / Instruction `92.59%`, `bootJar`(`94.7 MB`), 전체 변경 파일 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료.
  - **미실행 사항**: 로컬 PostgreSQL 18 `prod`(`ddl-auto: validate`) Flyway `V1`~`V6` 클린 마이그레이션·실기동 스모크 및 `FEATURES.md` 현행화는 `TASK-P18-QA-01`에서 수행.
