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

---

- [x] `TASK-P18-QA-01` Phase 18 Mail Sender 하드닝 및 Cloudflare R2 프로필 이미지(Flyway `V6`) 전체 회귀·`prod` 실기동 검증 및 `FEATURES.md` 현행화
  - **Phase**: Phase 18
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-26
  - **대상 브랜치 / 리비전**: `feat/task-p18-dev-01-02` (`6dcd50b`)
  - **목표**: 전체 Gradle 회귀(`check`, `jacocoTestReport`, `bootJar`)와 로컬 PostgreSQL 18 + Redis 7 `prod`(`ddl-auto: validate`) Flyway `V1`~`V6` 클린 마이그레이션·실 API 스모크(프로필 이미지 업로드/교체/삭제/조회/대시보드 `profileImageUrl` 전파/잘못된 매직 바이트 400/회원탈퇴 정리 및 비밀번호 재설정 요청 흐름)를 검증하고 `FEATURES.md`를 현행화한다.
  - **완료 기준 (DoD)**:
    - `.\gradlew.bat check jacocoTestReport bootJar --no-daemon` 전체 테스트 100% 통과(Checkstyle 0건, JaCoCo 회귀 없음).
    - 신규/기존 로컬 PostgreSQL 18 `prod` 기동에서 Flyway `V6` 적용 및 `ddl-auto: validate` 통과, 스모크 후 잔여 QA 계정 0건 확인.
    - `FEATURES.md`에 Phase 18 Mail Sender·프로필 이미지 기능 반영 및 `TASKS_PHASE_18.md` 원문 보관 완료.
  - **실제 결과**:
    - **전체 Gradle 독립 회귀 및 `bootJar` 빌드 검증 (JDK 25)**:
      - 실행 명령: `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun check jacocoTestReport --rerun bootJar --rerun --no-daemon` → **BUILD SUCCESSFUL (1m 2s)**.
      - JUnit(`build/test-results/test/TEST-*.xml`): **95개 클래스 / 421개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`; Phase 18 핵심 12개 테스트 클래스 / 58개 테스트 전량 통과 포함: `SmtpPasswordResetMailSenderTest` 4, `PasswordResetServiceTest` 7, `RedisPasswordResetTokenRepositoryTest` 2, `CloudflareR2StorageClientTest` 5, `ProfileImageProcessorTest` 4, `ProfileImageServiceTest` 3, `ProfileImageIntegrationTest` 4, `ProfileControllerTest` 6, `DashboardControllerTest` 4, `UserServiceTest` 9, `GlobalExceptionHandlerTest` 6, `Phase09SecurityHardeningIntegrationTest` 4).
      - Checkstyle(`build/reports/checkstyle/{main,test}.xml`): `main` **0건**, `test` **0건**.
      - JaCoCo(`build/reports/jacoco/test/jacocoTestReport.xml`): Line **91.38% (7000/7660)**, Instruction **92.56% (33058/35714)**, Branch **71.87% (2892/4024)** (회귀 없음).
      - `bootJar`: `build/libs/yakieum-back-0.0.1-SNAPSHOT.jar` (`94.7 MB`).
    - **로컬 PostgreSQL 18 + Redis 7 + 실 `CloudflareR2StorageClient`·`SmtpPasswordResetMailSender` `prod`(`ddl-auto: validate`) 실기동 스모크 검증 (57/57 PASS)**:
      - **시나리오 1 — 기존 로컬 `yakieum` DB 증분 마이그레이션 (`V5` → `V6` + `ddl-auto: validate`)**:
        - 기존 Flyway `V5`(rank=5) 상태의 `yakieum` DB에서 `SPRING_PROFILES_ACTIVE=prod` 기동 → `V6__phase18_profile_image.sql` 무손실 적용(`version=6, success=true`), `profiles` 컬럼(`profile_image_key VARCHAR(255) NULL`, `profile_image_url VARCHAR(500) NULL`) 확인, Hibernate `ddl-auto: validate` 및 `GET /actuator/health` `200 UP`(상세 미노출·`mail` 헬스 비활성) 통과.
      - **시나리오 2 — 신규 클린 DB(`yakieum_p18_qa`) `V1`~`V6` 클린 마이그레이션 + 루프백 R2 S3·SMTP 실 API 스모크**:
        - Flyway `V1`~`V6` 6개 마이그레이션 클린 적용 및 `ddl-auto: validate` 통과(`STORAGE_R2_ENABLED=true`, `PASSWORD_RESET_MAIL_ENABLED=true`, `RATE_LIMIT_ENABLED=true`).
        - RBAC 및 입력/장애 방어: `VIEWER` 업로드·삭제 차단(`403 PROFILE_ACCESS_DENIED`), 텍스트 위장 `.jpg` 매직 바이트 불일치 및 파일 누락(`400 PROFILE_IMAGE_INVALID`, R2 PUT 0회), 루프백 R2 `500` 장애 시 `502 STORAGE_UPLOAD_FAILED` 매핑 확인.
        - 실 `CloudflareR2StorageClient` + `ProfileImageProcessor` JPEG 업로드·전파 검증: APP1 EXIF GPS 마커 포함 `800×600` JPEG 업로드 → `200 OK`(`https://media.ttagyulab.com/profiles/1/<uuid>.jpg`, 내부 `profileImageKey` API 미노출, `X-RateLimit-Limit=10`), 루프백 R2 S3 실 와이어 검증(`AWS4-HMAC-SHA256` `region=auto`, 비청크 `Transfer-Encoding`, `Cache-Control: public, max-age=31536000, immutable`, `image/jpeg`, **`512×384`px 축소**, **EXIF GPS 마커 제거** 확인), `GET /api/v1/profiles`·`GET /api/v1/profiles/{id}`·`GET /api/v1/dashboard/today` 3종 DTO `profileImageUrl` 동일 전파 확인.
        - 교체·삭제·프로필 삭제 연쇄 정리 및 Rate Limit 검증: `600×400` 알파 PNG 교체 → `200 OK`(`.png`, **`512×341`px 축소·투명 채널 보존**) 및 이전 `.jpg` 키 `AFTER_COMMIT` R2 `DELETE` 확인; `DELETE /api/v1/profiles/{id}/image` → `200 OK`(`profileImageUrl=null`, `.png` 키 R2 `DELETE`, 반복 호출 멱등 `200 OK`); 보조 `CHILD` 프로필 이미지 업로드 후 `DELETE /api/v1/profiles/{childId}` → `ProfileService.deleteProfile` 연쇄 R2 `DELETE` 확인; 분당 10회 초과 11회차 업로드 → **`429 COMMON_TOO_MANY_REQUESTS`**(`Retry-After` 헤더 포함) 확인.
        - 실 `SmtpPasswordResetMailSender` + `PasswordResetService` 고아 토큰 정리 검증: 루프백 SMTP `550` 장애 시 `POST /api/v1/auth/password-reset/request` → `200 OK`(계정 열거 방지 유지) 및 실 Redis `auth:password-reset:*` **0건**(고아 토큰 즉시 삭제) 확인; 정상 SMTP 복구 후 요청 → `200 OK`, 루프백 SMTP가 캡처한 실 MIME 메일(`multipart/alternative`, `text/plain` + `text/html`, UTF-8 표시명 `From: =?UTF-8?...?= <no-reply@ttagyulab.com>`, HTML `김<script>약이음` → `김&lt;script&gt;약이음` XSS 이스케이프, `https://yakieum.ttagyulab.com/reset-password?token=...` 링크) 확인 → 메일에서 추출한 1회용 토큰으로 `POST /api/v1/auth/password-reset/confirm` `200 OK`, 기존 Access Token 즉시 `401` 무효화 및 새 비밀번호 로그인 `200 OK` 확인.
        - 회원탈퇴 연쇄 정리 및 잔여 QA 데이터 0건 검증: `SELF` 프로필 활성 R2 객체 1건 보유 상태에서 `DELETE /api/v1/users/me` → `200 OK` 및 `UserService.withdrawMe` `AFTER_COMMIT` R2 `DELETE`(`storedKeys=0`) 확인, `VIEWER` 탈퇴 후 클린 DB(`yakieum_p18_qa`) 및 기존 `yakieum` DB 잔여 QA 행 **0건** 확인, 임시 DB 삭제 및 Redis QA 키 정리 완료.
    - `FEATURES.md` 기능 카탈로그(`ErrorCode` 35개·Mail Sender 하드닝·회원탈퇴·프로필 CRUD·프로필 아바타 R2·대시보드) 및 Changelog 현행화 완료.
  - **진행 중 실패·판단 이력**:
    - 루프백 목 서버(`P18LiveMockBackends.java`) 초기 작성 시 `sendJson` 예외 선언(`IOException`) 및 `psql` 문자열 결합(`6:true`) 스크립트 단언문 2건을 즉시 교정한 뒤 시나리오 1·2 전체 57/57 항목 통과를 확인함(제품 결함 없음).
  - **검증 범위 및 증거**:
    - 독립 Gradle 재실행(`95개 클래스 / 421개 테스트` 100% 통과, Checkstyle `0`건, JaCoCo Line `91.38%`, `bootJar` `94.7 MB`), 기존 `yakieum` DB(`V5`→`V6`)·신규 `yakieum_p18_qa` DB(`V1`~`V6`) + Redis 7 + 실 R2/SMTP 어댑터 `prod` 실기동 스모크 57/57 통과(`users=0`, 임시 DB·Redis 키 정리), 제품 소스 코드(`src/main/`, `src/test/`) 무변경, 수정 문서 3종(`FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_18.md`) UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료.
  - **미실행 사항**:
    - 실 운영 Resend SMTP 도메인(`ttagyulab.com`) SPF/DKIM 인증 실메일 수신 및 실 Cloudflare R2 버킷(`yakieum-media`)·커스텀 도메인(`https://media.ttagyulab.com`) 업로드는 운영 환경변수 등록 및 `DEPLOYMENT_GUIDE.md` Step 12~13 배포 절차(프론트엔드 Phase 20 포함)에서 수행.
    - Phase 18 최종 검수·`SRS.md`/`API_SPEC.md` 완료 전환 및 릴리스 마감은 후속 `TASK-P18-PM-02`에서 수행.

---

- [x] `TASK-P18-PM-02` Phase 18 최종 검수, 백엔드·프론트엔드 활성 문서 최종 동기화 및 릴리스 마감
  - **Phase**: Phase 18
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-27
  - **선행 조건**: `TASK-P18-QA-01` 완료
  - **목표**: `TASK-P18-DEV-01`~`QA-01` 산출물과 Flyway `V6`·R2·Mail Sender 검증 증거를 최종 검수하고, `SRS.md`, `API_SPEC.md`(v2.2.0 완료 상태 전환), `README.md`, `FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_18.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`를 최종 동기화해 Phase 18을 마감한다.
  - **완료 기준 (DoD)**:
    - `TASKS.md` Phase 18 항목 완료 처리, `Recent Completions` 최대 5건 및 `TASKS_PHASE_18.md` 아카이브 링크 정합성 확인.
    - 수정 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 3줄 치환 외 100% 일치 확인.
  - **실제 결과**:
    - 코드·계약 최종 검수: 21개 컨트롤러 **70개 API 엔드포인트**·**35개 `ErrorCode`**(`PROFILE_IMAGE_INVALID`, `STORAGE_UPLOAD_FAILED` 포함), Flyway `V1`~`V6`(`V6__phase18_profile_image.sql`), `SmtpPasswordResetMailSender`(`HtmlUtils.htmlEscape`, `validateConfiguration`), `PasswordResetProperties`(`http://localhost:5173/reset-password`), `PasswordResetService`(발송 실패 시 고아 토큰 삭제), `CloudflareR2StorageClient`(`WHEN_REQUIRED`, `Cache-Control: public, max-age=31536000, immutable`), `ProfileImageProcessor`(`512×512`px 축소·EXIF 제거), `ProfileController` `POST`/`DELETE /api/v1/profiles/{profileId}/image`, DTO 3종(`ProfileDetailResponse`, `ProfileSummaryResponse`, `DashboardProfileSummaryResponse`) `profileImageUrl` 전파 및 `DEPLOYMENT_GUIDE.md` Step 12~13이 `SRS.md` `5.19`절·`API_SPEC.md` v2.2.0 계약과 100% 일치함을 확인함.
    - 백엔드·프론트엔드 활성 문서 v2.2.0 최종 동기화: `SRS.md`(패키지 트리 `global/storage`·`4.2 Profile` 이미지 컬럼 2종·`5.19`절 완료 전환), `API_SPEC.md`(`ErrorCode` 35개·요약표·`5.2`/`11.1` JSON 예시 `profileImageUrl` 보강·`5.7`절·`14.2` Phase 18 고도화 주석·구현 상태 안내 v2.2.0 완료 전환), `README.md`(Phase 18 완료 로드맵 및 Flyway `V6` 반영), `FEATURES.md`(Changelog 추가), `TASKS.md`(`OPEN_BACKLOG=0`, `RECENT=5`), `archive/TASKS_PHASE_18.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 전체를 v2.2.0 완료 상태로 최종 동기화함.
  - **검증 범위 및 증거**:
    - 대상 리비전: `6dcd50b` (`origin/main` `64554e0`과 코드 diff 0건 확인).
    - PM 독립 Gradle 재검증(JDK 25): `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun --no-daemon` → **BUILD SUCCESSFUL (1m 4s)**; JUnit **95개 클래스 / 421개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`), Checkstyle `main`/`test` **0건**, JaCoCo Line **91.38% (7000/7660)** / Instruction **92.56% (33058/35714)** / Branch **71.87% (2892/4024)**, `bootJar` `94.70 MB`.
    - 문서 무결성 검증: 수정 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md` 참조 치환 3줄(`API_SPEC_DIFF_LINES=6`) 외 100% 일치, `Phase 18 예정` 잔존 0건, `TASKS.md` `OPEN_BACKLOG=0`/`RECENT=5`, `src/` 및 과거 아카이브 `TASKS_PHASE_01`~`16` 무변경 확인 완료.
  - **미실행 사항**: 실 운영 Resend SMTP 도메인(`ttagyulab.com`) SPF/DKIM 실메일 발송, 실 Cloudflare R2 버킷(`yakieum-media`)·커스텀 도메인(`https://media.ttagyulab.com`) 연결 및 프론트엔드 Phase 20 연동은 운영 배포·프론트엔드 세션에서 수행함.
