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
