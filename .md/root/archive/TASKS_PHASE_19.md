# TASKS_PHASE_19.md - Phase 19 완료 작업 원문 보관

- **대상 Phase**: Phase 19 (Cloud Run `/secrets/.env[.properties]` SMTP 바인딩 핫픽스 및 `.env` 로딩 회귀·키 정합성 자동 감시 구축)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P19-PM-01` Cloud Run `yakieum-back-00010-lmg` `JavaMailSender is not configured` 기동 실패 원인 확정 및 Phase 19 P0 핫픽스 WBS 할당
  - **Phase**: Phase 19
  - **담당**: PM
  - **우선순위**: P0
  - **완료일**: 2026-11-27
  - **목표**:
    1. Cloud Run 리비전 `yakieum-back-00010-lmg` 기동 실패(`SmtpPasswordResetMailSender.validateConfiguration` → `IllegalStateException: JavaMailSender is not configured`)의 근본 원인을 바이트·바이트코드 수준으로 확정한다.
    2. `application.yaml`의 `/secrets/.env[.properties]`용 `SPRING_MAIL_*` 브리지 보완, Cloud Run 파일 import 경로 회귀 테스트, `.env.prod.example` ↔ `application.yaml` 키 브리지 누락 자동 감시 테스트 및 `.properties` ISO-8859-1 한글 주의사항 문서를 `TASKS.md` Backlog(Phase 19)에 할당한다.
  - **완료 기준 (DoD)**:
    - 기동 장애 원인(`application.yaml` `spring.mail.{host,port,username,password}` 브리지 누락) 및 잠재 결함(`.properties` ISO-8859-1 한글 발신자명 깨짐)을 코드·바이트코드 근거로 확정한다.
    - `TASKS.md` Backlog에 `TASK-P19-DEV-01`(P0)·`TASK-P19-QA-01`(P1) 2건을 등록하고 `Recent Completions` 최대 5건 규칙 및 `TASKS_PHASE_19.md` 보관 링크를 유지한다.
    - 제품 소스 코드(`src/`) 무변경, 수정·신설 문서 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 값 미노출 기준을 통과한다.
  - **실제 결과**:
    - `spring-boot-mail-4.1.2.jar`(`MailSenderPropertiesConfiguration` `@ConditionalOnProperty("spring.mail.host")`), `spring-boot-4.1.2.jar`(`PropertiesPropertySourceLoader` 기본 `StandardCharsets.ISO_8859_1`), `.env.prod` 원시 바이트 및 `application.yaml` 84개 키 전수 감사를 완료해 기동 실패 주원인(`SPRING_MAIL_{HOST,PORT,USERNAME,PASSWORD}` 4개 브리지 누락)과 잠재 결함(`PASSWORD_RESET_MAIL_FROM_NAME` ISO-8859-1 깨짐)을 확정함.
    - `TASKS.md` Backlog에 `TASK-P19-DEV-01`(P0) 및 `TASK-P19-QA-01`(P1)을 할당하고 `archive/TASKS_PHASE_19.md` 보관 및 Phase 19 보관 목록 링크를 연결함.
  - **검증 범위 및 증거**:
    - 바이트코드(`javap`)·원시 바이트(`ReadAllBytes`) 검증 완료, 수정·신설 문서(`TASKS.md`, `archive/TASKS_PHASE_19.md`) UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·`OPEN_BACKLOG=2`·`RECENT=5`·`src/` 무변경·시크릿 값 미노출 확인 완료.
  - **미실행 사항**: 코드·테스트·가이드 수정 및 `prod` `.properties` 파일 import 실기동 검증은 후속 `TASK-P19-DEV-01` 및 `TASK-P19-QA-01`에서 수행.

---

- [x] `TASK-P19-DEV-01` Cloud Run `/secrets/.env[.properties]` SMTP 바인딩 복구(`application.yaml`), 파일 import 회귀·키 정합성 감시 테스트 신설 및 ISO-8859-1 한글 발신자명 가이드 정비
  - **Phase**: Phase 19
  - **담당**: DEV
  - **우선순위**: P0
  - **완료일**: 2026-11-27
  - **GitHub Issue**: [#70](https://github.com/NewplayerKOR/yakieum-be/issues/70)
  - **목표**:
    1. `src/main/resources/application.yaml`의 `spring.mail` 블록에 `host: ${SPRING_MAIL_HOST:}`, `port: ${SPRING_MAIL_PORT:587}`, `username: ${SPRING_MAIL_USERNAME:}`, `password: ${SPRING_MAIL_PASSWORD:}` 브리지를 추가해 Cloud Run 볼륨 마운트(`/secrets/.env[.properties]`)와 OS 환경변수 양쪽 모두에서 `MailSenderAutoConfiguration`이 `JavaMailSender` 빈을 정상 생성하도록 수정한다.
    2. OS 환경변수 없이 실제 Cloud Run과 동일한 `spring.config.import=file:<임시 .env>[.properties]` 경로로 `ApplicationContext`를 기동하는 회귀 통합 테스트(`SmtpMailPropertiesImportIntegrationTest`: 정상 바인딩·UTF-8 `"약이음"` 기본값·`SPRING_MAIL_HOST` 누락 시 `IllegalStateException` Fail-Fast·`PASSWORD_RESET_MAIL_ENABLED=false` 호환)를 신설한다.
    3. 향후 `/secrets/.env` 키 브리지 누락 재발을 원천 차단하기 위해 `.env.prod.example`의 모든 활성·주석 키(Cloud Run OS 환경변수 `SPRING_PROFILES_ACTIVE` 제외)가 `application.yaml`에 `${KEY...}`로 참조되는지 검증하는 자동화 테스트(`EnvProdExampleBindingConsistencyTest`)를 신설한다.
    4. `.env.prod.example` 및 `.md/docs/DEPLOYMENT_GUIDE.md` Step 12에 `.properties` 파일의 `ISO-8859-1` 로딩 특성으로 인한 한글 발신자 표시명 깨짐 주의사항(`PASSWORD_RESET_MAIL_FROM_NAME` 생략 시 `application.yaml` UTF-8 기본값 `"약이음"` 적용, 커스텀 한글 시 `\uXXXX` 사용)을 반영한다.
  - **완료 기준 (DoD)**:
    - `SmtpMailPropertiesImportIntegrationTest` 및 `EnvProdExampleBindingConsistencyTest`가 신규 통과하고 기존 `SmtpPasswordResetMailSenderTest` 포함 전체 테스트 100% 통과.
    - `.\gradlew.bat check --no-daemon` 통과(Checkstyle `main`/`test` 0건), `.env.prod.example`·`DEPLOYMENT_GUIDE.md` UTF-8(No BOM)·`CJK=0`·실제 시크릿 미노출 확인.
  - **실제 결과**:
    - 수정 전 재현 확인: `SmtpMailPropertiesImportIntegrationTest`(실 `src/main/resources/application.yaml` + `--spring.config.import=file:<임시 .env>[.properties]`)에서 Cloud Run 장애와 동일한 `IllegalStateException: JavaMailSender is not configured`를, `EnvProdExampleBindingConsistencyTest`에서 브리지 누락 4종(`SPRING_MAIL_{HOST,PORT,USERNAME,PASSWORD}`)과 비-ASCII 활성 키(`PASSWORD_RESET_MAIL_FROM_NAME`)를 정확히 재현함.
    - `src/main/resources/application.yaml` `spring.mail` 블록에 `host: ${SPRING_MAIL_HOST:}`, `port: ${SPRING_MAIL_PORT:587}`, `username: ${SPRING_MAIL_USERNAME:}`, `password: ${SPRING_MAIL_PASSWORD:}` 브리지를 추가함(`management.health.mail.enabled: ${ACTUATOR_HEALTH_MAIL_ENABLED:false}` 유지).
    - `SmtpMailPropertiesImportIntegrationTest`(정상 바인딩·UTF-8 `"약이음"` 기본값·`\uXXXX` 커스텀 한글·`SPRING_MAIL_HOST` 누락/공백 Fail-Fast·`PASSWORD_RESET_MAIL_ENABLED=false` 호환) 및 `EnvProdExampleBindingConsistencyTest`(79개 키 중 `SPRING_PROFILES_ACTIVE` 제외 전수 브리지 검증 및 활성 키 ASCII 전용 검증)를 신설함.
    - `.env.prod.example`, `.env.example`, `.md/docs/DEPLOYMENT_GUIDE.md` Step 12(`12-3`)에 `.properties` `ISO-8859-1` 한글 깨짐 방지 주의사항(`PASSWORD_RESET_MAIL_FROM_NAME` 생략 권장, 커스텀 시 `\uXXXX` 사용)을 반영함.
  - **검증 범위 및 증거**:
    - 실행 명령: `.\gradlew.bat compileJava compileTestJava checkstyleMain checkstyleTest --no-daemon` 및 `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun bootJar --rerun --no-daemon`.
    - 결과: Checkstyle(`main`/`test`) **0건**, JUnit **97개 클래스 / 427개 테스트 100% 통과**(`failures=0, errors=0, skipped=0`; 신규 `SmtpMailPropertiesImportIntegrationTest` 4/4, `EnvProdExampleBindingConsistencyTest` 2/2, 기존 `SmtpPasswordResetMailSenderTest` 포함), JaCoCo Line **91.38%** (`7,000/7,660`) / Instruction **92.56%** (`33,058/35,714`) / Branch **71.89%** (`2,893/4,024`), `bootJar`(`yakieum-back-0.0.1-SNAPSHOT.jar`, `94.7 MB`), 수정·신설 파일 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료.
  - **미실행 사항**: OS `SPRING_MAIL_*` 미주입 `prod` `bootJar` 실기동 루프백 SMTP 스모크 및 `FEATURES.md` 현행화는 후속 `TASK-P19-QA-01`에서 수행.

---

- [x] `TASK-P19-QA-01` Phase 19 Cloud Run `/secrets/.env[.properties]` SMTP 바인딩 핫픽스 전체 회귀, 파일 볼륨 경로 `prod` 실기동 스모크 및 `FEATURES.md` 현행화
  - **Phase**: Phase 19
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-27
  - **대상 브랜치 / 리비전**: `fix/task-p19-dev-01` (`ef95eda`)
  - **목표**: 전체 Gradle 회귀(`check`, `jacocoTestReport`, `bootJar`)와 함께, OS 환경변수에 `SPRING_MAIL_*`를 일절 주입하지 않고 오직 `--spring.config.import=file:<임시 .env>[.properties]` 파일 경로만으로 `prod` `bootJar`를 기동해 루프백 SMTP 실발송(UTF-8 발신자 표시명 `"약이음"` 깨짐 없음)·`SPRING_MAIL_HOST` 누락 Fail-Fast를 검증하고 `FEATURES.md`를 현행화한다.
  - **완료 기준 (DoD)**:
    - `.\gradlew.bat check jacocoTestReport bootJar --no-daemon` 전체 테스트 100% 통과(Checkstyle 0건, JaCoCo 회귀 없음).
    - OS `SPRING_MAIL_*` 미주입 + `--spring.config.import=file:...[.properties]` `prod` 실기동 스모크에서 `fromName=약이음` 정상 기동·루프백 SMTP UTF-8 수신·`SPRING_MAIL_HOST` 누락 Fail-Fast 및 잔여 QA 데이터 0건 확인.
    - `FEATURES.md` 변경 이력 반영 및 `TASKS_PHASE_19.md` 원문 보관 완료.
  - **실제 결과**:
    - **전체 Gradle 독립 회귀 및 `bootJar` 빌드 검증 (JDK 25)**:
      - 실행 명령: `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun check jacocoTestReport --rerun bootJar --rerun --no-daemon` → **BUILD SUCCESSFUL (1m)**.
      - JUnit(`build/test-results/test/TEST-*.xml`): **97개 클래스 / 427개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`; Phase 19 핵심 4개 클래스 / 17개 테스트 전량 통과 포함: `SmtpMailPropertiesImportIntegrationTest` 4, `EnvProdExampleBindingConsistencyTest` 2, `SmtpPasswordResetMailSenderTest` 4, `PasswordResetServiceTest` 7).
      - Checkstyle(`build/reports/checkstyle/{main,test}.xml`): `main` **0건**, `test` **0건**.
      - JaCoCo(`build/reports/jacoco/test/jacocoTestReport.xml`): Line **91.38% (7000/7660)**, Instruction **92.56% (33058/35714)**, Branch **71.89% (2893/4024)** (회귀 없음).
      - `bootJar`: `build/libs/yakieum-back-0.0.1-SNAPSHOT.jar` (`94.7 MB`).
    - **Cloud Run 동등 파일 볼륨(`--spring.config.import=file:<임시 .env>[.properties]`) 단독 `prod` 실기동 스모크 검증 (19/19 PASS)**:
      - 격리 조건: 빈 임시 작업 디렉터리(워크스페이스 `.env` 격리), OS 환경변수에서 모든 `SPRING_MAIL_*`·`PASSWORD_RESET_*`·`DB_*`·`REDIS_*` 등 제거 후 오직 `SPRING_PROFILES_ACTIVE=prod` 1개만 주입, 나머지 전체 설정은 `--spring.config.import=file:<임시 .env>[.properties]`로만 공급.
      - **시나리오 A (정상 기동 + 루프백 SMTP UTF-8 실발송)**: `PASSWORD_RESET_MAIL_FROM_NAME` 생략 + `SPRING_MAIL_{HOST,PORT,USERNAME,PASSWORD}` 파일 공급 → `prod`(`ddl-auto: validate`) 정상 기동(`/api/health` `200 yakieum-back`, `/actuator/health` `200 UP` 상세 미노출), 기동 로그 `SMTP 비밀번호 재설정 메일 발송기가 활성화되었습니다. fromName=약이음` 확인 → QA 가입(`qa-p19@yakieum.com`) → `POST /api/v1/auth/password-reset/request` `200 OK` → 루프백 SMTP 수신 실 MIME 헤더 `From: =?UTF-8?B?7JW97J207J2M?= <no-reply@ttagyulab.com>` → UTF-8 디코딩 결과 정확히 **`약이음 <no-reply@ttagyulab.com>`**(깨짐 0건), `multipart/alternative`(`text/plain`+`text/html`) 및 토큰 추출 → `confirm` `200 OK` → 새 비밀번호 로그인 `200 OK` → `DELETE /api/v1/users/me` `200 OK` 확인.
      - **시나리오 B (`\uXXXX` 커스텀 한글)**: `.properties`에 `PASSWORD_RESET_MAIL_FROM_NAME=\uC57D\uC774\uC74C \uC54C\uB9BC` 지정 → 정상 기동 및 기동 로그 `fromName=약이음 알림` 확인.
      - **시나리오 C (`SPRING_MAIL_HOST` 누락 Fail-Fast)**: `PASSWORD_RESET_MAIL_ENABLED=true` + `SPRING_MAIL_HOST` 누락 → 비정상 종료(`exitCode=1`) 및 정확한 원인 로그 `SMTP mail host is not configured` 확인.
      - **시나리오 D (`PASSWORD_RESET_MAIL_ENABLED=false` 호환)**: `SPRING_MAIL_HOST` 미설정 상태에서 `MockPasswordResetMailSender` 정상 기동(`/api/health` `200 OK`) 확인.
      - 잔여 QA 정리: 로컬 `yakieum` DB `users=0`, 임시 디렉터리 및 Redis QA 키 정리 완료.
    - `FEATURES.md` 기능 카탈로그(`Auth & User` 비밀번호 재설정·Mail Sender) 및 Changelog 현행화 완료.
  - **진행 중 실패·판단 이력**: 제품·스모크 결함 없이 4개 시나리오 19/19 전량 1회 통과.
  - **검증 범위 및 증거**:
    - 독립 Gradle 재실행(`97개 클래스 / 427개 테스트` 100% 통과, Checkstyle `0`건, JaCoCo Line `91.38%`, `bootJar` `94.7 MB`), OS `SPRING_MAIL_*` 미주입 파일 import 단독 `prod` 실기동 스모크 19/19 통과(`users=0`), 제품 소스 코드(`src/main/`, `src/test/`) 무변경, 수정 문서 3종(`FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_19.md`) UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료.
  - **미실행 사항**:
    - 운영 반영: 로컬 `.env.prod`(및 GCP Secret Manager `phill-log-secrets-key` 새 버전)에서 `PASSWORD_RESET_MAIL_FROM_NAME` 주석 처리 권장 후 본 핫픽스를 `main`에 병합·재배포해 Cloud Run 실기동 및 Resend 실메일 수신 최종 확인.
