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

- [ ] `TASK-P17-DEV-01` 서버리스 알림 스케줄러 HTTP 트리거 3종(`/api/internal/scheduler/{tick,daily-maintenance,low-stock}`), `X-Scheduler-Secret` 보안 인가, Upstash Redis Smart Gate 및 `alarmEnabled` 필터 구현
  - **Phase**: Phase 17 | **담당**: DEV | **우선순위**: P0
  - **선행 조건**: `TASK-P17-PM-01` 완료 (`SRS.md` `5.18`절, `API_SPEC.md` `15`절)
  - **목표**:
    1. `SchedulingTriggerProperties`(`yakieum.scheduling.trigger-secret`, `due-cache-enabled`)와 `SecurityConfig` 내 `/api/internal/scheduler/**` 전용 상수 시간(`MessageDigest.isEqual`) `X-Scheduler-Secret` 인가(시크릿 미설정·불일치 시 Fail-Closed `403`)를 구현한다.
    2. `SchedulerDueCacheService`(Upstash Redis 키 `yakieum:scheduler:next-due-epoch-sec`, Fail-Open) 및 `InternalSchedulerController`(`tick`, `daily-maintenance`, `low-stock`)를 구현해 `tick` 유휴 시 DB 트랜잭션·JPA 호출 없이 즉시 `200 OK { skipped: true }`를 반환하여 Neon 자동 절전을 보호한다.
    3. `IntakeLogRepository.findPendingDueForReminder`에 `schedule.alarmEnabled = true AND schedule.active = true` 필터를 추가하고, `IntakeNotificationBatchService.computeNextDueTime(now)`(정시·스누즈·미복용 마감·다음 자정 KST 중 최솟값) 및 스케줄/복약/프로필/일일생성 변경 시 Smart Gate 캐시 무효화 훅을 연동한다.
  - **완료 기준 (DoD)**:
    - `X-Scheduler-Secret` 누락/불일치/미설정 시 `403`, 정상 시크릿 시 `200` 응답 확인.
    - Redis Smart Gate 히트 시 `IntakeLogRepository`/DB 호출 0회(Zero-DB), 미스·도래·Redis 장애(Fail-Open) 시 정상 배치 실행 및 다음 도래 시각 갱신 단위/통합 테스트 통과.
    - `alarmEnabled = false` 스케줄이 정시 알림 대상에서 제외됨을 테스트로 검증.
    - `.\gradlew.bat check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).

- [ ] `TASK-P17-DEV-02` `VapidWebPushSender` `Encoding.AES128GCM`·`Urgency: HIGH` 표준화·단위 테스트, `WebPushEventListener` Cloud Run 제한 시간 대기, `POST /api/v1/notifications/test` 진단 API 및 배포 가이드 갱신
  - **Phase**: Phase 17 | **담당**: DEV | **우선순위**: P0
  - **선행 조건**: `TASK-P17-PM-01` 완료 (`SRS.md` `5.18`절, `API_SPEC.md` `10.10`절; `TASK-P17-DEV-01`과 병행 가능)
  - **목표**:
    1. `VapidWebPushSender`가 구형 `Encoding.AESGCM` 대신 `Encoding.AES128GCM` + `Urgency.HIGH` 헤더로 발송하고, 4xx/5xx 실패 시 응답 본문 요약(최대 300자, 민감정보 제외)을 로깅하도록 개선하며 실제 P-256 키쌍 기반 `VapidWebPushSenderTest` 단위 테스트를 신설한다.
    2. `WebPushProperties`에 `awaitDispatchTimeoutMs`(`VAPID_AWAIT_DISPATCH_TIMEOUT_MS`, 기본 `8000`ms)를 추가하고 `WebPushEventListener`가 Virtual Threads 병렬 발송 결과를 제한 시간 내 대기(타임아웃 시 경고 로그 후 예외 격리)하도록 수정해 Cloud Run CPU 동결 중단 문제를 해소한다.
    3. `POST /api/v1/notifications/test`(인증 사용자 활성 구독 즉시 진단 발송, `TEST_NOTIFICATION` 유형으로 `notification_logs` 미적재, `NotificationTestResponse` 반환, `RateLimitFilter` 사용자당 분당 5회 제한)를 구현한다.
    4. `application.yaml`, `.env.prod.example`, `.md/docs/DEPLOYMENT_GUIDE.md`(Step 11: `SCHEDULER_TRIGGER_SECRET` 등록 및 GCP Cloud Scheduler 무료 3 Job 생성·검증 가이드)를 갱신한다.
  - **완료 기준 (DoD)**:
    - `VapidWebPushSenderTest`, `WebPushEventListenerTest`, `NotificationControllerTest`(`POST /api/v1/notifications/test` 및 Rate Limit) 신규/확장 테스트 통과.
    - `.env.prod.example` 및 `DEPLOYMENT_GUIDE.md`에 실제 시크릿 값 미노출, UTF-8(No BOM)·`CJK=0` 준수.
    - `.\gradlew.bat check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).

- [ ] `TASK-P18-DEV-01` 운영 Mail Sender 하드닝 — SMTP 타임아웃, HTML+Plain-Text 멀티파트 템플릿, 발신자 표시명, 기본 URL 교정, 실패 시 토큰 정리 및 Resend 기준 배포 가이드
  - **Phase**: Phase 18 | **담당**: DEV | **우선순위**: P1
  - **선행 조건**: `TASK-P18-PM-01` 완료 (`SRS.md` `5.19`절 1항)
  - **목표**:
    1. `application.yaml` 및 `.env.prod.example`에 `spring.mail` 연결·읽기·쓰기 타임아웃(5,000ms)·STARTTLS 필수 설정을 추가하고, `yakieum.password-reset.reset-url-base` 기본값을 `http://localhost:5173/reset-password`로 교정하며 `mail-from-name`(기본 `"약이음"`)을 추가한다.
    2. `SmtpPasswordResetMailSender`를 `MimeMessage` + `MimeMessageHelper` UTF-8 HTML+Plain-Text 멀티파트(`HtmlUtils.htmlEscape` 적용, `"약이음 <no-reply@...>"` 발신자 표시명, 수신자 마스킹 오류 로그)로 고도화하고 기동 시 설정 정합성을 점검한다.
    3. `PasswordResetService`에서 메일 발송 실패 시 Redis에 저장된 미전송 1회용 토큰을 즉시 삭제(고아 토큰 정리)하며 계정 열거 방지 응답 정책을 유지한다.
    4. `.md/docs/DEPLOYMENT_GUIDE.md`에 Step 12(Resend SMTP + `ttagyulab.com` Cloudflare DNS SPF/DKIM 기준, Brevo/Gmail 호환 설정 및 실발송 검증)를 추가한다.
  - **완료 기준 (DoD)**:
    - `SmtpPasswordResetMailSenderTest`(HTML+Text 멀티파트, XSS 이스케이프, 발신자 표시명, 미구성 예외) 및 `PasswordResetServiceTest`(메일 실패 시 Redis 토큰 정리) 통과.
    - `.env.prod.example`·`DEPLOYMENT_GUIDE.md` 시크릿 값 미노출 및 UTF-8(No BOM)·`CJK=0` 확인.
    - `.\gradlew.bat check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).

- [ ] `TASK-P18-DEV-02` Cloudflare R2 Storage 도입 및 프로필 아바타 이미지 업로드·교체·삭제(`POST`/`DELETE /api/v1/profiles/{profileId}/image`)·Flyway `V6`·탈퇴 연쇄 정리 구현
  - **Phase**: Phase 18 | **담당**: DEV | **우선순위**: P1
  - **선행 조건**: `TASK-P18-PM-01` 완료 (`SRS.md` `5.19`절 2~5항, `API_SPEC.md` `5.7`절; `TASK-P18-DEV-01`과 병행 가능)
  - **목표**:
    1. `build.gradle.kts`에 `software.amazon.awssdk:s3` + `url-connection-client`(Netty 제외)를 추가하고 `V6__phase18_profile_image.sql`(`profiles.profile_image_key`, `profile_image_url` nullable)을 작성한다.
    2. `global/storage`에 `R2StorageProperties`, `ObjectStorageClient`, `CloudflareR2StorageClient`(`endpointOverride`, `region("auto")`, `chunkedEncodingEnabled(false)`, `pathStyleAccessEnabled(true)`, `RequestChecksumCalculation.WHEN_REQUIRED`, `ResponseChecksumValidation.WHEN_REQUIRED`, `Cache-Control: public, max-age=31536000, immutable`), `MockObjectStorageClient`, `StorageObjectDeleteEvent`(`AFTER_COMMIT`)을 구현한다.
    3. `ProfileImageProcessor`(순수 Java `ImageIO`: 5MB 이하, JPEG/PNG/WebP 매직 바이트 검증, JPEG/PNG 최대 `512×512`px 축소·재인코딩으로 EXIF GPS 제거), `ErrorCode` 2종(`PROFILE_IMAGE_INVALID`, `STORAGE_UPLOAD_FAILED`), `POST`/`DELETE /api/v1/profiles/{profileId}/image`(`EDITOR` 이상, 계정별 분당 10회 Rate Limit), DTO 3종(`ProfileDetailResponse`, `ProfileSummaryResponse`, `DashboardProfileSummaryResponse`) `profileImageUrl` 전파 및 `ProfileService.deleteProfile`·`UserService.withdrawMe` `AFTER_COMMIT` R2 객체 연쇄 정리를 구현한다.
    4. `.env.prod.example` 및 `.md/docs/DEPLOYMENT_GUIDE.md` Step 13(Cloudflare R2 버킷 `yakieum-media`, 커스텀 도메인 `https://media.ttagyulab.com`, API 토큰 등록)을 갱신한다.
  - **완료 기준 (DoD)**:
    - `ProfileImageProcessorTest`, `CloudflareR2StorageClientTest`, `ProfileImageIntegrationTest`(업로드·교체 시 이전 키 `AFTER_COMMIT` 삭제, DB 롤백 보상 삭제, 프로필 삭제·회원탈퇴 연쇄 R2 정리, `VIEWER` 403·비허용 파일 400·Rate Limit 429) 통과.
    - `.\gradlew.bat check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).

### [QA / DevOps]

- [ ] `TASK-P17-QA-01` Phase 17 서버리스 알림 파이프라인 전체 회귀, Smart Gate Zero-DB·`AES128GCM`·테스트 알림 실기동 검증 및 `FEATURES.md` 현행화
  - **Phase**: Phase 17 | **담당**: QA / DevOps | **우선순위**: P1
  - **선행 조건**: `TASK-P17-DEV-01`, `TASK-P17-DEV-02` 완료
  - **목표**: `TASK-P17-DEV-01`~`DEV-02` 구현 결과에 대해 전체 Gradle 회귀(`check`, `jacocoTestReport`, `bootJar`)와 로컬 PostgreSQL 18 + Redis 7 `prod`(`ddl-auto: validate`) 실기동 스모크(`/api/internal/scheduler/{tick,daily-maintenance,low-stock}` 시크릿 인증·Redis Smart Gate `skipped=true`/`false` 분기·`POST /api/v1/notifications/test` 진단 응답·`alarmEnabled=false` 제외)를 검증하고 `FEATURES.md`를 현행화한다.
  - **완료 기준 (DoD)**:
    - `.\gradlew.bat check jacocoTestReport bootJar --no-daemon` 전체 테스트 100% 통과(Checkstyle 0건, JaCoCo 회귀 없음).
    - 로컬 `prod` 프로파일 실서버 스모크에서 `403`/`200` 시크릿 차단, Smart Gate 스킵·무효화·도래 발송, `notification_logs` 적재 및 잔여 QA 데이터 0건 확인.
    - `FEATURES.md`에 Phase 17 알림 진단·서버리스 트리거 명세 반영 및 `TASKS_PHASE_17.md` 원문 보관 완료.

- [ ] `TASK-P18-QA-01` Phase 18 Mail Sender 하드닝 및 Cloudflare R2 프로필 이미지(Flyway `V6`) 전체 회귀·`prod` 실기동 검증 및 `FEATURES.md` 현행화
  - **Phase**: Phase 18 | **담당**: QA / DevOps | **우선순위**: P1
  - **선행 조건**: `TASK-P18-DEV-01`, `TASK-P18-DEV-02` 완료
  - **목표**: 전체 Gradle 회귀(`check`, `jacocoTestReport`, `bootJar`)와 로컬 PostgreSQL 18 + Redis 7 `prod`(`ddl-auto: validate`) Flyway `V1`~`V6` 클린 마이그레이션·실 API 스모크(프로필 이미지 업로드/교체/삭제/조회/대시보드 `profileImageUrl` 전파/잘못된 매직 바이트 400/회원탈퇴 정리 및 비밀번호 재설정 요청 흐름)를 검증하고 `FEATURES.md`를 현행화한다.
  - **완료 기준 (DoD)**:
    - `.\gradlew.bat check jacocoTestReport bootJar --no-daemon` 전체 테스트 100% 통과(Checkstyle 0건, JaCoCo 회귀 없음).
    - 신규/기존 로컬 PostgreSQL 18 `prod` 기동에서 Flyway `V6` 적용 및 `ddl-auto: validate` 통과, 스모크 후 잔여 QA 계정 0건 확인.
    - `FEATURES.md`에 Phase 18 Mail Sender·프로필 이미지 기능 반영 및 `TASKS_PHASE_18.md` 원문 보관 완료.

### [PM]

- [ ] `TASK-P17-PM-02` Phase 17 최종 검수, 백엔드·프론트엔드 활성 문서 최종 동기화 및 릴리스 마감
  - **Phase**: Phase 17 | **담당**: PM | **우선순위**: P1
  - **선행 조건**: `TASK-P17-QA-01` 완료
  - **목표**: `TASK-P17-DEV-01`~`QA-01` 산출물과 검증 증거를 최종 검수하고, `SRS.md`, `API_SPEC.md`(구현 예정 → 구현·검증 완료 상태 전환), `README.md`, `FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_17.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`를 v2.1.0 완료 상태로 최종 동기화해 Phase 17을 마감한다.
  - **완료 기준 (DoD)**:
    - `TASKS.md` Phase 17 항목 완료 처리, `Recent Completions` 최대 5건 및 `TASKS_PHASE_17.md` 아카이브 링크 정합성 확인.
    - 수정 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 3줄 치환 외 100% 일치 확인.

- [ ] `TASK-P18-PM-02` Phase 18 최종 검수, 백엔드·프론트엔드 활성 문서 최종 동기화 및 릴리스 마감
  - **Phase**: Phase 18 | **담당**: PM | **우선순위**: P1
  - **선행 조건**: `TASK-P18-QA-01` 완료
  - **목표**: `TASK-P18-DEV-01`~`QA-01` 산출물과 Flyway `V6`·R2·Mail Sender 검증 증거를 최종 검수하고, `SRS.md`, `API_SPEC.md`(v2.2.0 완료 상태 전환), `README.md`, `FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_18.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`를 최종 동기화해 Phase 18을 마감한다.
  - **완료 기준 (DoD)**:
    - `TASKS.md` Phase 18 항목 완료 처리, `Recent Completions` 최대 5건 및 `TASKS_PHASE_18.md` 아카이브 링크 정합성 확인.
    - 수정 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 3줄 치환 외 100% 일치 확인.

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P18-PM-01` Phase 18 운영 Mail Sender 하드닝 및 Cloudflare R2 프로필 이미지 업로드 `SRS.md`/`API_SPEC.md` v2.2.0 개정, Phase 18 WBS 할당 및 프론트엔드 계약 문서 동기화 (완료일: 2026-11-26)
  - 핵심 결과: 사용자 승인 계획(Phase 18/20 독립 분리, Resend SMTP 기준 + Brevo/Gmail 호환, Cloudflare R2 `https://media.ttagyulab.com`)에 따라 `SRS.md` v2.2.0(`5.19`절·ERD)과 `API_SPEC.md` v2.2.0(`5.7`절 `POST`/`DELETE /api/v1/profiles/{profileId}/image`, `profileImageUrl` 전파, 신규 `ErrorCode` 2종, 합계 70개 API·35개 `ErrorCode`)을 개정하고, `TASKS.md` Backlog에 Phase 18 WBS 4건(`DEV-01`~`DEV-02`, `QA-01`, `PM-02`)을 추가 등록하며 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`를 동기화함.
  - 검증 범위: 수정·신설 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_18.md` 보관·`Recent Completions` 5건 제한(`OPEN_BACKLOG=8`) 및 `src/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_18.md](archive/TASKS_PHASE_18.md)

- [x] `TASK-P17-PM-01` Phase 17 서버리스 알림 파이프라인 정상화 `SRS.md`/`API_SPEC.md` v2.1.0 개정, Phase 17 WBS 할당 및 프론트엔드 계약 문서 동기화 (완료일: 2026-11-26)
  - 핵심 결과: 운영 실측 진단(운영 `SCHEDULING_ENABLED=false`·Cloud Run `min-instances=0`/CPU Throttling·`VapidWebPushSender` `AESGCM` 기본값·`alarmEnabled` 미필터)에 기반해 `SRS.md` v2.1.0(`5.18`절)과 `API_SPEC.md` v2.1.0(신규 4개 엔드포인트: `POST /api/v1/notifications/test`, `POST /api/internal/scheduler/{tick,daily-maintenance,low-stock}`, 합계 68개)을 확정 개정하고, `TASKS.md` Backlog에 Phase 17 WBS 4건(`DEV-01`~`DEV-02`, `QA-01`, `PM-02`)을 등록하며 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`를 동기화함.
  - 검증 범위: 수정 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_17.md` 보관·`Recent Completions` 5건 제한(`OPEN_BACKLOG=4`) 및 `src/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_17.md](archive/TASKS_PHASE_17.md)

- [x] `TASK-P16-PM-02` Phase 16 `약이음 (yakieum)` 리브랜딩 최종 검수, 백엔드·프론트엔드 전체 활성 문서 최종 현행화 및 릴리스 마감 (완료일: 2026-11-26)
  - 핵심 결과: `com.yakieum` 347개 Java 파일(`main` 262 / `test` 85)·20개 컨트롤러 64개 API·33개 `ErrorCode` 보존 및 코드·설정·워크플로우·배포 가이드 365개 파일 잔존 구 브랜드 0건을 최종 검수하고, 백엔드 활성 문서(`SRS.md`, `API_SPEC.md`, `README.md`, `AGENTS.md`, `REBRANDING_YAKIEUM_GUIDE.md`, `FEATURES.md`, `TASKS.md`, `TASKS_PHASE_16.md`) 및 프론트엔드 전달 문서 4종(`front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW,REBRANDING_YAKIEUM_GUIDE}.md`) 전체를 `약이음 (yakieum)` v2.0.0 완료 상태로 최종 동기화해 Phase 16 릴리스를 마감함.
  - 검증 범위: PM 독립 Gradle 재검증(JUnit `85개 클래스 / 370개 테스트` 100% 통과, Checkstyle 0건, JaCoCo Line `90.70%` / Instruction `91.83%`), 활성 문서 12종 UTF-8(No BOM)·`FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md`(`DIFF=6`)·`REBRANDING_YAKIEUM_GUIDE.md`(`DIFF=0`) 일치, `OPEN_BACKLOG=0`/`RECENT=5` 및 `src/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

- [x] `TASK-P16-QA-01` Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 잔존 키워드 전수 감사, 전체 회귀 및 `yakieum` DB 실서버 스모크 검증 (완료일: 2026-11-26)
  - 핵심 결과: 코드·설정·워크플로우·배포 가이드 365개 파일 전수 감사에서 잔존 구 브랜드(`phillog`/`phill-log`/`필로그`/`PL-`) **0건**을 확인하고, 전체 Gradle 회귀(`85개 클래스 / 370개 테스트`, Checkstyle 0건, JaCoCo Line `90.77%`, `yakieum-back-0.0.1-SNAPSHOT.jar`) 및 로컬 PostgreSQL 18 신규 `yakieum` DB + Redis 7 `prod`(`ddl-auto: validate`) Flyway `V1`~`V5` 기동·실 API 스모크(`/api/health` `yakieum-back`, `/actuator/health` 상세 미노출, `/actuator/prometheus` `application="yakieum-back"`, 초대 코드 `YI-`, CSV/JSON 내보내기 `yakieum-intake-...`)를 통과한 뒤 `FEATURES.md`를 `약이음 (yakieum)` 기준으로 현행화함.
  - 검증 범위: 전수 감사 365개 파일 0건, JUnit 85개 클래스 / 370개 테스트 100% 통과, 신규 `yakieum` DB Flyway `V1`~`V5`(`pg_trgm` GIN 5종)·`prod` 실 API 스모크(잔여 QA 계정 0건), 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

- [x] `TASK-P16-DEV-02` `약이음 (yakieum)` Tier 3 리브랜딩 (2) — 설정·Docker·프로퍼티/메트릭(`yakieum.*`)·대외 노출 문자열(`yakieum-back`, `YI-`, `yakieum-intake-`, 메일·OAuth2) 일괄 전환 (완료일: 2026-11-25)
  - 핵심 결과: `docker-compose.yml`, `.env.example`, `.env.prod.example`, `.github/workflows/{ci,deploy-cloudrun}.yml`(`yakieum`/`yakieum-back`), `DEPLOYMENT_GUIDE.md`, `application.yaml`(main/test), `V1__init.sql`, Spring 프로퍼티·조건 빈 10종(`yakieum.*`), 메트릭 4종(`yakieum.*`), 대외 노출 문자열(`yakieum-back`, `YI-`, `yakieum-intake-`, `"약이음 사용자"`, `"[약이음] 비밀번호 재설정 안내"`) 및 56개 테스트 파일 전면 전환(`OAuth2ClientTest` 폴백·`SmtpPasswordResetMailSenderTest` 추가)을 완료함.
  - 검증 범위: 전수 감사 잔존 구 브랜드 **0건**, Gradle Checkstyle(`main`/`test` 0건)·JUnit **85개 클래스 / 370개 테스트 100% 통과**·JaCoCo Line `90.77%`·변경 90개 파일 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 검증 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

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
- [Phase 13 완료 보관 기록 (TASKS_PHASE_13.md)](archive/TASKS_PHASE_13.md)
- [Phase 14 완료 보관 기록 (TASKS_PHASE_14.md)](archive/TASKS_PHASE_14.md)
- [Phase 15 완료 보관 기록 (TASKS_PHASE_15.md)](archive/TASKS_PHASE_15.md)
- [Phase 16 완료 보관 기록 (TASKS_PHASE_16.md)](archive/TASKS_PHASE_16.md)
- [Phase 17 완료 보관 기록 (TASKS_PHASE_17.md)](archive/TASKS_PHASE_17.md)
- [Phase 18 완료 보관 기록 (TASKS_PHASE_18.md)](archive/TASKS_PHASE_18.md)
