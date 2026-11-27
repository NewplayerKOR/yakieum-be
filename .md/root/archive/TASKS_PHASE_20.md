# TASKS_PHASE_20.md - Phase 20 완료 작업 원문 보관

- **대상 Phase**: Phase 20 (이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 도입 — 무분별한 계정 생성·타인 이메일 선점 방지, Redis 전용 Zero-DB 아키텍처, 기존 Resend SMTP 설정 자동 재사용)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P20-PM-01` Phase 20 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 `SRS.md`/`API_SPEC.md` v2.3.0 개정, Phase 20 WBS 할당 및 프론트엔드 계약 문서 동기화
  - **Phase**: Phase 20
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-27
  - **목표**:
    1. 사용자 승인 설계안(방식 A: 가입 전 6자리 인증코드 OTP 선인증·Redis 전용 Zero-DB, 기가입 이메일 `409 USER_EMAIL_DUPLICATED` 반환 후 프론트엔드 로그인/비밀번호 찾기 유도, 기존 Resend SMTP 환경변수 자동 폴백 재사용)을 `SRS.md` v2.3.0(`5.20`절) 및 `API_SPEC.md` v2.3.0(`4.1.1`·`4.1.2`절, `SignupRequest.emailVerificationToken`, 신규 `ErrorCode` 4종, 합계 72개 API·39개 `ErrorCode`)에 확정 반영한다.
    2. `origin/main`(`db7b409`, Phase 19 Cloud Run SMTP 바인딩 핫픽스 완료)과 작업 ID 충돌을 피하기 위해 본 기능을 **Phase 20**으로 배정하고, `TASKS.md` Backlog에 실행 WBS 3건(`TASK-P20-DEV-01`, `TASK-P20-QA-01`, `TASK-P20-PM-02`)을 등록한다.
    3. `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 3종을 v2.3.0 계약 및 `409` → 로그인/비밀번호 찾기 유도 UX 가이드로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v2.3.0(`5.20`절) 및 `API_SPEC.md` v2.3.0(72개 API·39개 `ErrorCode`)에 6자리 OTP 선인증, 60초 쿨다운·일 10회·5회 시도 제한, 1회용 `emailVerificationToken` 바인딩 및 Phase 19 `EnvProdExampleBindingConsistencyTest` 정합성 요구사항이 명시된다.
    - `TASKS.md` Backlog에 Phase 20 DEV/QA/PM 작업 3건이 등록되고 `Recent Completions` 최대 5건 규칙 및 `TASKS_PHASE_20.md` 보관 링크가 유지된다.
    - `front/.md/docs/*` 3종이 v2.3.0으로 동기화되고 모든 수정 문서가 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `SRS.md` v2.3.0(`5.20`절 신설), `API_SPEC.md` v2.3.0(`1.3`·`2`·`4.1`·`4.1.1`·`4.1.2`절 개정, 72개 API·39개 `ErrorCode`), `README.md`(Phase 19 완료·Phase 20 명세 확정 반영), `FEATURES.md`(Changelog 기록), `TASKS.md`(Phase 20 WBS 3건 등록·최근 완료 5건 유지·Phase 20 보관 링크 연결), `archive/TASKS_PHASE_20.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정·신설 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄(`API_SPEC_DIFF_LINES=6`) 외 100% 일치·`TASKS.md` `OPEN_BACKLOG=3`/`RECENT=5`·`src/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (코드 구현 및 테스트·실기동 스모크 검증은 후속 `TASK-P20-DEV-01` 및 `TASK-P20-QA-01`에서 수행).

---

- [x] `TASK-P20-DEV-01` 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증(`POST /api/v1/auth/signup/email-verification/{request,confirm}`), Redis 저장소, `Smtp`/`Mock` 메일 발송기, `AuthService` 1회용 토큰 검증 및 Rate Limit 구현
  - **Phase**: Phase 20
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-27
  - **선행 조건**: `TASK-P20-PM-01` 완료
  - **목표**:
    1. `SRS.md` v2.3.0(`5.20`절) 및 `API_SPEC.md` v2.3.0(`4.1`, `4.1.1`, `4.1.2`절)에 따라 `SignupEmailVerificationProperties`(`yakieum.email-verification.*`, 기존 `PASSWORD_RESET_MAIL_*` 자동 폴백 체이닝), `ErrorCode` 4종(`AUTH_EMAIL_VERIFICATION_INVALID`, `AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED`, `AUTH_EMAIL_VERIFICATION_COOLDOWN`, `AUTH_EMAIL_SEND_FAILED`; 총 39개), `RedisSignupEmailVerificationRepository`(6자리 코드 salt+SHA-256 해시·TTL 5분·60초 쿨다운·일일 10회 카운터·1회용 `verificationToken` `GETDEL` 소비·TTL 15분)를 구현한다.
    2. `SignupVerificationMailSender` 인터페이스와 `SmtpSignupVerificationMailSender`(기존 `JavaMailSender` 재사용·UTF-8 HTML+Plain-Text 멀티파트·`HtmlUtils.htmlEscape`·기동 Fail-Fast·수신자 마스킹·코드 원문 미로깅) / `MockSignupVerificationMailSender`를 구현한다.
    3. `SignupEmailVerificationService`·`SignupEmailVerificationController`(`POST /api/v1/auth/signup/email-verification/{request,confirm}`)를 구현해 기가입 이메일 `409 USER_EMAIL_DUPLICATED` 사전 차단, SMTP 실패 시 Redis 코드·쿨다운 키 즉시 롤백 삭제 + `502 AUTH_EMAIL_SEND_FAILED`, 5회 오입력 시 코드 폐기(`400 AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED`), 일치 시 1회용 `verificationToken` 발급을 처리한다.
    4. `SignupRequest.emailVerificationToken` 및 `AuthService.signup()` 토큰 검증·원자적 소비(`prod` `required=true` 기본, `local`/`test` `required=false` 기본; `required=false`라도 토큰 전달 시 검증), `SecurityConfig` `permitAll()`, `RateLimitFilter`(`/request` IP 분당 5회·`/confirm` IP 분당 10회), `application.yaml`, `.env.example`, `.env.prod.example`(모든 신규 키 `application.yaml` 브리지 일치 및 활성 키 ASCII 전용 — `EnvProdExampleBindingConsistencyTest` 준수) 및 `DEPLOYMENT_GUIDE.md`를 갱신한다.
  - **완료 기준 (DoD)**:
    - 단위·통합 테스트(`SignupEmailVerificationServiceTest`, `SmtpSignupVerificationMailSenderTest`, `RedisSignupEmailVerificationRepositoryTest`, `SignupEmailVerificationIntegrationTest`(`required=true` 전 시나리오), `EnvProdExampleBindingConsistencyTest`, `Phase09SecurityHardeningIntegrationTest`) 전체 통과.
    - Gradle Checkstyle `main`/`test` 0건, 전체 테스트 100% 통과, JaCoCo 회귀 없음, `bootJar` 빌드 성공, 실제 시크릿 값 미노출 및 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0` 확인.
  - **실제 결과**:
    - `ErrorCode` 4종 추가(총 39개), `SignupEmailVerificationProperties`(`yakieum.email-verification.*`, `PASSWORD_RESET_MAIL_*` 자동 폴백 체이닝), `SignupEmailVerificationRepository`·`RedisSignupEmailVerificationRepository`(쿨다운 `SET NX EX`·일일 KST 카운터 `INCR`/`EXPIRE`/`DECR`·코드 Hash `salt`/`codeHash`/`attempts` + `HINCRBY` 영구키 `-1` TTL 방어·1회용 토큰 `GET` 사전 대조 + `GETDEL` 원자적 소비) 구현 완료.
    - `SignupVerificationMailSender`·`SmtpSignupVerificationMailSender`(기존 `JavaMailSender` 재사용, UTF-8 HTML+Plain-Text 멀티파트, `HtmlUtils.htmlEscape`, `@PostConstruct` Fail-Fast, 수신자 마스킹, 코드 원문 미로깅)·`MockSignupVerificationMailSender` 구현 완료.
    - `SignupEmailVerificationRequest`/`RequestResponse`/`ConfirmRequest`/`ConfirmResponse`, `SignupEmailVerificationService`(기가입 `409`·쿨다운/일일 상한 `429`·SMTP 실패 롤백 `502`·상수 시간 해시 비교·5회 오입력 폐기 `400`·32바이트 URL-safe Base64 토큰 발급), `SignupEmailVerificationController` 구현 완료.
    - `SignupRequest.emailVerificationToken`·`AuthService.signup()`(`required=true` 필수 및 `required=false` 시 토큰 전달 검증·이메일 일치 확인 후 `GETDEL` 1회 소비), `SecurityConfig` `permitAll()`·`@EnableConfigurationProperties` 등록, `RateLimitProperties`·`RateLimitFilter`(`/request` IP 분당 5회, `/confirm` IP 분당 10회), `application.yaml`(`prod` 기본 `required=true`), `.env.example`, `.env.prod.example`, `DEPLOYMENT_GUIDE.md` Step 12 갱신 완료.
    - 테스트 4종 신설(`SignupEmailVerificationServiceTest`, `SmtpSignupVerificationMailSenderTest`, `RedisSignupEmailVerificationRepositoryTest`, `SignupEmailVerificationIntegrationTest`) 및 4종 보강(`AuthServiceTest`, `GlobalExceptionHandlerTest`, `SmtpMailPropertiesImportIntegrationTest`, `Phase09SecurityHardeningIntegrationTest`).
  - **실패 및 판단 이력**:
    - 초기 Checkstyle 실행에서 `AuthServiceTest.java` 미사용 import(`OAuth2LoginResponse`) 1건 검출 → 즉시 제거 후 Checkstyle `main`/`test` 0건 통과.
    - 초기 통합 테스트에서 `SignupEmailVerificationIntegrationTest`가 공백 포함 이메일(`"  OTP-User@Yakieum.com "`)을 MockMvc `@Valid @Email`에 전달해 `400`을 수신 → `@Valid` 스펙에 맞게 대소문자 정규화 검증(`"OTP-User@Yakieum.com"`)으로 정정 후 전 테스트 100% 통과.
    - `AuthService.signup()`에서 중복 이메일 확인 전 토큰·이메일 일치를 사전 확인하고 일치 시에만 `GETDEL` 소비하도록 설계해, 기가입 완료 후 동일 토큰 재사용 시 `400 AUTH_EMAIL_VERIFICATION_INVALID`를 일관 반환하고 타 이메일 위조 요청이 정상 사용자의 미사용 토큰을 파기하지 않도록 보호함.
  - **검증 명령 및 결과** (대상 브랜치: `feat/task-p20-dev-01`, GitHub Issue `#72`):
    - `.\gradlew.bat compileJava compileTestJava checkstyleMain checkstyleTest --no-daemon` → **BUILD SUCCESSFUL** (Checkstyle `main`/`test` 0건).
    - `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun bootJar --rerun --no-daemon` → **BUILD SUCCESSFUL**.
    - JUnit: **101개 클래스 / 450개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`; 신규 4개 클래스 포함 +23건).
    - JaCoCo: Line `91.39%` (`7,277/7,963`), Instruction `92.59%` (`34,365/37,115`), Branch `72.25%` (`3,020/4,180`), Method `94.61%` (`1,299/1,373`), Class `99.39%` (`324/326`) — 전 지표 회귀 없음(소폭 상승).
    - `bootJar`: `build/libs/yakieum-back-0.0.1-SNAPSHOT.jar` (`94.73 MB`).
    - 파일 감사: 수정·신설 전체 파일 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·실제 시크릿 패턴 0건(`AUDIT_ISSUES=0`).
  - **미실행 사항 (후속 인계)**:
    - 실제 PostgreSQL 18 + Redis 7 + 루프백 SMTP 환경의 `prod`(`SIGNUP_EMAIL_VERIFICATION_REQUIRED=true`) `bootJar` 실기동 스모크 검증 및 `FEATURES.md` 현행화는 후속 `TASK-P20-QA-01`에서 독립 수행함.

---

- [x] `TASK-P20-QA-01` Phase 20 회원가입 이메일 인증코드(OTP) 선인증 전체 회귀, `prod`(`SIGNUP_EMAIL_VERIFICATION_REQUIRED=true`) 루프백 SMTP 실기동 스모크 검증 및 `FEATURES.md` 현행화
  - **Phase**: Phase 20
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-27
  - **선행 조건**: `TASK-P20-DEV-01` 완료
  - **대상 브랜치 / 리비전**: `feat/task-p20-dev-01` (`c6f876c`)
  - **목표**: 전체 Gradle 회귀(`check`, `jacocoTestReport`, `bootJar`)와 로컬 PostgreSQL 18 + Redis 7 + 루프백 SMTP `prod`(`ddl-auto: validate`, `SIGNUP_EMAIL_VERIFICATION_REQUIRED=true`, `PASSWORD_RESET_MAIL_ENABLED=true`) 실기동 스모크(미인증 가입 차단 `400` → 코드 발송 UTF-8 HTML/Plain 수신 → 60초 쿨다운 `429` → 5회 오입력 폐기 `400` → 재발송 후 인증 확인 → 타 이메일 토큰 위조 차단 `400` → 정상 가입 `201` → 동일 토큰 재사용 차단 `400` → 기가입 이메일 `409 USER_EMAIL_DUPLICATED` → SMTP 장애 시 고아 키 롤백·`502 AUTH_EMAIL_SEND_FAILED` → IP Rate Limit `429` → 잔여 QA 데이터 `0`건 정리)를 검증하고 `FEATURES.md`를 현행화한다.
  - **완료 기준 (DoD)**:
    - `.\gradlew.bat check jacocoTestReport bootJar --no-daemon` 전체 테스트 100% 통과(Checkstyle 0건, JaCoCo 회귀 없음).
    - 로컬 `prod` 실기동 스모크 전 시나리오 통과 및 잔여 QA 계정·Redis 키 0건 확인, `FEATURES.md` 현행화 및 `TASKS_PHASE_20.md` 원문 보관 완료.
  - **실제 결과**:
    - **전체 Gradle 독립 회귀 및 `bootJar` 빌드 검증 (JDK 25)**:
      - 실행 명령: `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun check jacocoTestReport --rerun bootJar --rerun --no-daemon` → **BUILD SUCCESSFUL (1m 2s)**.
      - JUnit(`build/test-results/test/TEST-*.xml`): **101개 클래스 / 450개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`; Phase 20 핵심 9개 테스트 클래스 전량 통과: `SignupEmailVerificationServiceTest` 8/8, `SmtpSignupVerificationMailSenderTest` 5/5, `RedisSignupEmailVerificationRepositoryTest` 4/4, `SignupEmailVerificationIntegrationTest` 3/3, `AuthServiceTest` 12/12, `GlobalExceptionHandlerTest` 6/6, `SmtpMailPropertiesImportIntegrationTest` 5/5, `Phase09SecurityHardeningIntegrationTest` 4/4, `EnvProdExampleBindingConsistencyTest` 2/2).
      - Checkstyle(`build/reports/checkstyle/{main,test}.xml`): `main` **0건**, `test` **0건**.
      - JaCoCo(`build/reports/jacoco/test/jacocoTestReport.xml`): Line **91.41% (7,279/7,963)**, Instruction **92.61% (34,374/37,115)**, Branch **72.25% (3,020/4,180)**, Method **94.68% (1,300/1,373)**, Class **99.39% (324/326)** (회귀 없음).
      - `bootJar`: `build/libs/yakieum-back-0.0.1-SNAPSHOT.jar` (`94.73 MB`).
    - **로컬 `prod` 루프백 SMTP 실기동 스모크 검증 (14개 시나리오 / 44/44 PASS)**:
      - 격리 기동 조건: 빈 임시 작업 디렉터리(워크스페이스 `.env` 격리), OS 환경변수는 `SPRING_PROFILES_ACTIVE=prod` 1개만 주입, 나머지 전체 설정은 Cloud Run과 동일하게 `--spring.config.import=file:<임시 .env>[.properties]`로 공급(`SIGNUP_EMAIL_VERIFICATION_REQUIRED=true`, `PASSWORD_RESET_MAIL_ENABLED=true`, `PASSWORD_RESET_MAIL_FROM=no-reply@ttagyulab.com`, `EMAIL_VERIFICATION_MAIL_*` 및 `PASSWORD_RESET_MAIL_FROM_NAME` 생략으로 자동 폴백 및 UTF-8 `"약이음"` 실증).
      - **시나리오 1 (기동·헬스·발송기)**: `prod`(`ddl-auto: validate`) 정상 기동, `/api/health` `200 yakieum-back`, `/actuator/health` `200 UP`(상세 미노출), 기동 로그 `SMTP 회원가입 인증 메일 발송기가 활성화되었습니다. fromName=약이음` 확인.
      - **시나리오 2 (미인증 가입 차단)**: 토큰 누락 `POST /api/v1/auth/signup` → `400 AUTH_EMAIL_VERIFICATION_INVALID`, PostgreSQL `users` 행 증가 `0`건.
      - **시나리오 3 (코드 발송·UTF-8 HTML/Plain 수신)**: 대소문자 혼용 `QA-P20-Alpha@yakieum.com` → `200 OK` (`email=qa-p20-alpha@yakieum.com`, `expiresInSeconds=300`, `resendCooldownSeconds=60`), 루프백 SMTP MIME `From` 디코딩 `약이음 <no-reply@ttagyulab.com>`, `Subject` `[약이음] 회원가입 이메일 인증코드 안내`, `multipart/alternative`(`text/plain`+`text/html`) 양쪽 6자리 코드 포함, Redis `code`/`cooldown`/`daily` 키 생성 확인.
      - **시나리오 4 (보안 로그 감사)**: 서버 stdout/stderr 전체 로그에서 발급된 6자리 코드 원문 `0`건 노출, SMTP 오류 로그 마스킹(`to=qa***@yakieum.com`) 및 원문 이메일 미노출 확인.
      - **시나리오 5 (60초 쿨다운)**: 즉시 재요청 → `429 AUTH_EMAIL_VERIFICATION_COOLDOWN`, 추가 메일 발송 `0`건.
      - **시나리오 6 (5회 오입력 폐기)**: 1~4회 `400 AUTH_EMAIL_VERIFICATION_INVALID`, 5회째 `400 AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED`, Redis 코드 키 즉시 삭제(`EXISTS=0`), 직후 원래 정코드 입력 시 `400 AUTH_EMAIL_VERIFICATION_INVALID`.
      - **시나리오 7 (재발송 및 인증 확인)**: 쿨다운 만료 후 재발송 `200 OK` → 신규 6자리 코드 `confirm` `200 OK` + 1회용 `verificationToken` (`expiresInSeconds=900`), 코드 키 삭제(`EXISTS=0`) 및 토큰 키 생성(`EXISTS=1`).
      - **시나리오 8 (타 이메일 토큰 위조 차단)**: 타 이메일 + 위 `verificationToken` 가입 시도 → `400 AUTH_EMAIL_VERIFICATION_INVALID`, 정상 사용자의 Redis 토큰 키 보존(`EXISTS=1`) 확인.
      - **시나리오 9 (정상 가입 `201`)**: 검증된 이메일 + `verificationToken` → `201 Created`(JWT + `HttpOnly`/`Secure` `refresh_token` 쿠키), Redis 토큰 `GETDEL` 소비(`EXISTS=0`), `GET /api/v1/users/me` `200 OK`.
      - **시나리오 10 (동일 토큰 재사용 차단)**: 직전 토큰 재사용 가입 시도 → `400 AUTH_EMAIL_VERIFICATION_INVALID`.
      - **시나리오 11 (기가입 이메일 사전 차단)**: 가입 완료 이메일로 `request` 호출 → `409 USER_EMAIL_DUPLICATED`, 추가 메일 발송 `0`건.
      - **시나리오 12 (SMTP 장애 롤백 `502` 및 복구)**: 루프백 SMTP `550` 오류 모드에서 `502 AUTH_EMAIL_SEND_FAILED` 반환 및 Redis `code`·`cooldown`·`daily` 3종 키 전량 롤백(`EXISTS=0`) 확인, 정상 복구 직후 쿨다운 없이 즉시 `200 OK` 재발송 성공.
      - **시나리오 13 (IP Rate Limit `429`)**: `/request` 전용 IP 5회 통과 + 6회째 `429 COMMON_TOO_MANY_REQUESTS`(`X-RateLimit-Limit: 5`, `Retry-After`), `/confirm` 전용 IP 10회 통과 + 11회째 `429 COMMON_TOO_MANY_REQUESTS`(`X-RateLimit-Limit: 10`, `Retry-After`).
      - **시나리오 14 (QA 데이터 정리)**: `DELETE /api/v1/users/me` `200 OK`, PostgreSQL 기존 로컬 계정 baseline 보존 및 `qa-p20-%` 잔여 `0`건, Redis `auth:signup-verify:*`·`rate-limit:auth:signup-email-verify:*` 키 `0`건 확인.
    - `FEATURES.md` 기능 카탈로그(`System / Common` 39개 `ErrorCode`, `Auth & User` 회원가입 토큰 바인딩·사전 6자리 OTP 선인증) 및 Changelog 현행화 완료.
  - **진행 중 실패·판단 이력**:
    - 1차 스모크 실행에서 기능·보안 단언 41건은 전량 통과했으나, 로컬 `yakieum` DB에 기존 개발용 계정 2건이 존재해 스크립트의 `users=0` 전제 3건(`Pre-check`, `Scenario 2`, `Post-check`)이 실패함(제품 결함 아님). 기존 로컬 계정 baseline을 보존하면서 증가분 `0`건 및 `qa-p20-%` 잔여 `0`건을 검증하도록 스크립트를 보정해 재실행한 결과 **44/44 100% 통과**함.
  - **검증 범위 및 증거**:
    - 독립 Gradle 재실행(`101개 클래스 / 450개 테스트` 100% 통과, Checkstyle `0`건, JaCoCo Line `91.41%` / Instruction `92.61%` / Branch `72.25%`, `bootJar` `94.73 MB`), 로컬 `prod` 루프백 SMTP 실기동 스모크 14개 시나리오 44/44 통과(QA 계정·Redis 키 잔여 `0`건), 제품 소스 코드(`src/main/`, `src/test/`) 무변경, 수정 문서 3종(`FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_20.md`) UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료.
  - **미실행 사항 (배포 후 운영 수락 및 PM 마감 인계)**:
    - 실제 외부 Resend SMTP 전달 및 운영 Cloud Run 배포 후 실수신 확인은 `TASK-P20-PM-02` 마감·`main` 병합·운영 배포 이후 수락 검증 범위임.

---

- [x] `TASK-P20-PM-02` Phase 20 최종 검수, 백엔드·프론트엔드 활성 문서 v2.3.0 최종 완료 동기화 및 릴리스 마감
  - **Phase**: Phase 20
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-27
  - **선행 조건**: `TASK-P20-QA-01` 완료
  - **목표**: `TASK-P20-DEV-01`~`QA-01` 완료 산출물과 검증 증거를 최종 검수하고 `SRS.md`, `API_SPEC.md`(72개 API·39개 `ErrorCode` 완료 전환), `README.md`, `FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_20.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 전체를 v2.3.0 완료 상태로 동기화해 Phase 20을 마감한다.
  - **완료 기준 (DoD)**:
    - `TASKS.md` `OPEN_BACKLOG=0`, `RECENT=5`, 수정 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 3줄 치환 외 100% 일치 확인.
  - **실제 결과**:
    - 코드·계약 최종 검수: 22개 컨트롤러 **72개 API 엔드포인트**·**39개 `ErrorCode`**(`AUTH_EMAIL_VERIFICATION_INVALID`, `AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED`, `AUTH_EMAIL_VERIFICATION_COOLDOWN`, `AUTH_EMAIL_SEND_FAILED` 포함), `SignupEmailVerificationController`(`/request`, `/confirm`)·DTO 4종·`SignupEmailVerificationService`·`RedisSignupEmailVerificationRepository`(`getAndDelete`)·`SmtpSignupVerificationMailSender`(`HtmlUtils.htmlEscape`, `validateConfiguration`)·`SignupEmailVerificationProperties`·`SignupRequest.emailVerificationToken`·`AuthService`·`SecurityConfig`·`RateLimitFilter`·`application.yaml`·`.env.prod.example`·`DEPLOYMENT_GUIDE.md` Step 12 등 22개 계약 항목이 `SRS.md` `5.20`절 및 `API_SPEC.md` v2.3.0과 100% 일치함을 확인함.
    - 백엔드·프론트엔드 활성 문서 v2.3.0 최종 동기화: `SRS.md`(v2.3.0 완료·`5.20`절 완료 전환), `API_SPEC.md`(v2.3.0 72개 API·39개 `ErrorCode` 완료 전환·전 섹션 `(Phase 20 예정)`→`(Phase 20 신규)` 전환), `README.md`(Phase 20 완료 로드맵 반영), `FEATURES.md`(Changelog 추가), `TASKS.md`(`OPEN_BACKLOG=0`, `RECENT=5`), `archive/TASKS_PHASE_20.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 전체를 v2.3.0 완료 상태로 최종 동기화함.
  - **검증 범위 및 증거**:
    - 대상 리비전: `c6f876c` (`origin/main` `e2d4c6c`과 코드 diff 0건 확인).
    - PM 독립 Gradle 재검증(JDK 25): `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun --no-daemon` → **BUILD SUCCESSFUL (58s)**; JUnit **101개 클래스 / 450개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`), Checkstyle `main`/`test` **0건**, JaCoCo Line **91.39% (7277/7963)** / Instruction **92.59% (34365/37115)** / Branch **72.25% (3020/4180)**, `bootJar` `94.73 MB`.
    - 문서 무결성 검증: 활성 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md` 참조 치환 3줄(`API_SPEC_DIFF_LINES=6`) 외 100% 일치, 활성 명세 내 잔존 `Phase 20 예정` / `구현 예정` 0건, `TASKS.md` `OPEN_BACKLOG=0`/`RECENT=5`, `src/` 및 과거 아카이브 `TASKS_PHASE_01`~`19` 무변경 확인 완료.
  - **미실행 사항**: 실제 외부 Resend SMTP 운영 전달 확인 및 프론트엔드 `SignupPage.tsx` 연동은 운영 배포·프론트엔드 후속 세션에서 수행함.
