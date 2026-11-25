# TASKS_PHASE_16.md - Phase 16 완료 작업 원문 보관

- **대상 Phase**: Phase 16 (`약이음 (yakieum)` Tier 3 전면 리브랜딩 — Java 패키지 `com.yakieum` 346개 파일 이전, 설정·Docker·메트릭·대외 문자열 및 문서 v2.0.0 일괄 전환)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P16-PM-01` Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 `SRS.md`/`API_SPEC.md` v2.0.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 16
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-25
  - **목표**:
    1. `main`을 `origin/main`(`b2f00dc`, Phase 14~15 반영 완료)으로 최신 동기화한다.
    2. 확정된 신규 브랜드 **`약이음 (yakieum)`** Tier 3 전면 리브랜딩 매핑 기준(`com.yakieum`, `YakieumBackApplication`, `yakieum-back`, `yakieum.*`, Docker/DB `yakieum`, 초대코드 `YI-XXXX-XXXX`, 내보내기 파일명 `yakieum-intake-...`, 메일·OAuth2 기본 닉네임)을 `SRS.md` v2.0.0(`5.17`절) 및 `API_SPEC.md` v2.0.0에 확정 반영한다.
    3. `TASKS.md` Backlog에 Phase 16 실행 WBS 4건(`TASK-P16-DEV-01`, `TASK-P16-DEV-02`, `TASK-P16-QA-01`, `TASK-P16-PM-02`)을 등록하고 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 3종을 v2.0.0 사전 계약 상태로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v2.0.0(`5.17`절) 및 `API_SPEC.md` v2.0.0(64개 API·33개 `ErrorCode` 유지)에 `약이음 (yakieum)` Tier 3 리브랜딩 계약과 과거 아카이브 보존 원칙이 명시된다.
    - `TASKS.md` Backlog에 Phase 16 DEV/QA/PM 작업 4건이 등록되고 `Recent Completions` 최대 5건 규칙 및 `TASKS_PHASE_16.md` 보관 링크가 유지된다.
    - `front/.md/docs/*` 3종이 v2.0.0과 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `main`을 `origin/main`(`b2f00dc`)으로 최신 동기화 완료.
    - `SRS.md` v2.0.0, `API_SPEC.md` v2.0.0, `README.md`, `TASKS.md`, `archive/TASKS_PHASE_16.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 개정·동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정 문서 8종 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=4`·`src/main/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (구현·검증은 `TASK-P16-DEV-01`~`DEV-02` 및 `TASK-P16-QA-01`에서 수행).

---

- [x] `TASK-P16-DEV-01` `약이음 (yakieum)` Tier 3 리브랜딩 (1) — Java 루트 패키지 `com.phillog` → `com.yakieum` 346개 파일 전면 이전 및 빌드/메인 클래스 정비
  - **Phase**: Phase 16
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-25
  - **관련 Issue / 브랜치**: Issue `#60` / `feat/task-p16-dev-01`
  - **목표**: `SRS.md` v2.0.0(`5.17`절) 기준에 따라 `build.gradle.kts`(`group = "com.yakieum"`), `settings.gradle.kts`(`rootProject.name = "yakieum-back"`), `src/main/java/com/phillog/**` → `src/main/java/com/yakieum/**`, `src/test/java/com/phillog/**` → `src/test/java/com/yakieum/**` 346개 Java 파일 패키지·import 전면 이전 및 `PhillLogBackApplication` → `YakieumBackApplication` 개명을 수행한다.
  - **완료 기준 (DoD)**:
    - `src/main/java/com/phillog` 및 `src/test/java/com/phillog` 디렉터리 완전 제거, `Dockerfile` JAR 경로 호환 확인.
    - `.\gradlew.bat clean check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).
  - **실제 결과**:
    - `build.gradle.kts` `group = "com.yakieum"`, `settings.gradle.kts` `rootProject.name = "yakieum-back"` 전환 완료.
    - `git mv`로 `src/main/java/com/phillog/**`(262개) → `src/main/java/com/yakieum/**`, `src/test/java/com/phillog/**`(84개) → `src/test/java/com/yakieum/**` 총 346개 Java 파일 이전 및 `com.phillog` → `com.yakieum` 치환 완료(JPQL FQN 5곳 포함: `IntakeLogRepository` 3곳, `ProfileShareRepository` 2곳).
    - `PhillLogBackApplication` → `YakieumBackApplication`, `PhillLogBackApplicationTests` → `YakieumBackApplicationTests` 개명 및 구 `com/phillog` 디렉터리 완전 제거 확인(`old_main_exists=False`, `old_test_exists=False`, 잔존 `com.phillog`/`PhillLog` 0건).
    - `Dockerfile` 17행(`cp build/libs/*-SNAPSHOT.jar /workspace/app.jar`)과 신규 `bootJar` 산출물 `build/libs/yakieum-back-0.0.1-SNAPSHOT.jar`(86.76 MB) 및 `META-INF/MANIFEST.MF`(`Start-Class: com.yakieum.YakieumBackApplication`, `Implementation-Title: yakieum-back`) 호환 확인 완료.
    - `TASK-P16-DEV-02` 범위(설정·`phillog.*` 프로퍼티/메트릭·대외 문자열·Docker/워크플로우)는 경계를 유지해 미변경 처리함.
  - **진행 중 실패·판단 이력**:
    - 최초 `clean check` 실행 시 백그라운드 IntelliJ IDEA(`idea64.exe`) JPS 자동 컴파일러가 `:clean` 직후 `build/classes/java/main`을 동시 덮어써 `:test` 도중 일시적 `ClassNotFoundException` 발생을 확인함. `build/classes` 안정화 후 `checkstyleMain`, `checkstyleTest`, `test`, `jacocoTestReport`, `bootJar` 전 태스크를 `--rerun`으로 재실행해 100% 통과를 검증함.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean compileJava compileTestJava --no-daemon` 컴파일 성공 후 `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun bootJar --rerun --no-daemon` **BUILD SUCCESSFUL (53s)**.
    - JUnit: **84개 테스트 클래스 / 366개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`), Checkstyle `main`/`test` 위반 **0건**.
    - JaCoCo (`build/reports/jacoco/test/jacocoTestReport.xml`): Line **90.41% (6251/6914)**, Instruction **91.54% (29733/32480)**, Branch **70.91% (2540/3582)**.
    - UTF-8 무결성 전수 검사: 348개 파일(346개 Java + 2개 Gradle) + 수정 문서 2종 `BOM=0`, `U+FFFD=0`, `CJK=0`, `DecodeErr=0`.
  - **미실행 사항**: `docker build` 실기동 및 설정·`phillog.*`·대외 노출 문자열 전환은 후속 `TASK-P16-DEV-02` 및 `TASK-P16-QA-01`에서 수행함.

---

- [x] `TASK-P16-DEV-02` `약이음 (yakieum)` Tier 3 리브랜딩 (2) — 설정·Docker·프로퍼티/메트릭(`yakieum.*`)·대외 노출 문자열(`yakieum-back`, `YI-`, `yakieum-intake-`, 메일·OAuth2) 일괄 전환
  - **Phase**: Phase 16
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-25
  - **관련 Issue / 브랜치**: Issue `#62` / `feat/task-p16-dev-02`
  - **목표**: `SRS.md` v2.0.0(`5.17`절), `API_SPEC.md` v2.0.0 및 DB·Cloud Run 전면 재생성 방침에 따라 `docker-compose.yml`, `.env.example`, `.env.prod.example`, `.github/workflows/{ci,deploy-cloudrun}.yml`, `.md/docs/DEPLOYMENT_GUIDE.md`, `application.yaml`(main/test), `V1__init.sql`, `@ConfigurationProperties`/`@ConditionalOnProperty` 10개 클래스(`phillog.*` → `yakieum.*`), `DrugSyncOrchestrator` 메트릭 4종(`yakieum.*`), 대외 노출 문자열(`yakieum-back`, `YI-`, `yakieum-intake-`, `"약이음 사용자"`, `"[약이음] 비밀번호 재설정 안내"` / `약이음(yakieum)`) 및 전체 테스트 기대값을 일괄 전환한다.
  - **완료 기준 (DoD)**:
    - `src/` 전체(`V1__init.sql` 포함), `build.gradle.kts`, `settings.gradle.kts`, `docker-compose.yml`, `.env.example`, `.env.prod.example`, `Dockerfile`, `.github/workflows/*`, `.md/docs/DEPLOYMENT_GUIDE.md` 내 잔존 `phillog`/`phill-log`/`필로그`/`"PL-` **0건**.
    - `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 84+ 클래스 / 366+ 테스트 100% 통과(Checkstyle 0건).
  - **실제 결과**:
    - 인프라·설정·워크플로우·SQL 전환: `docker-compose.yml`(`yakieum-local`/`yakieum-postgres`/`yakieum-redis`/`yakieum`/`yakieum_user`/볼륨), `.env.example`, `.env.prod.example`(`asia-northeast1`, `https://yakieum.ttagyulab.com`), `.github/workflows/ci.yml`(`yakieum-back:ci-check`), `.github/workflows/deploy-cloudrun.yml`(`ARTIFACT_REGISTRY_REPO: yakieum`, `CLOUD_RUN_SERVICE: yakieum-back`), `.md/docs/DEPLOYMENT_GUIDE.md`, `application.yaml`(main/test, `yakieum-back`, `yakieum.*`, `jdbc:h2:mem:yakieum_test`), `V1__init.sql`(2행 주석) 전면 전환 완료.
    - 운영 Java 22개 파일 전환: `@ConfigurationProperties`/`@ConditionalOnProperty` 10개 클래스(`yakieum.*`), `DrugSyncOrchestrator` 메트릭 4종(`yakieum.mfds.api.duration`, `yakieum.drug.swr.*`), `HealthController`(`yakieum-back`), `IntakeExportController`(`yakieum-intake-`), `ProfileShareService`(`YI-`), `GoogleOAuth2Client`/`KakaoOAuth2Client`(`"약이음 사용자"`, `@google.yakieum.local`/`@kakao.yakieum.local`), `SmtpPasswordResetMailSender`(`"[약이음] 비밀번호 재설정 안내"`, `약이음(yakieum)`), `WebPushProperties`(`mailto:admin@yakieum.com`), `PasswordResetProperties`(`no-reply@yakieum.com`) 및 Javadoc 5곳 전환 완료.
    - 테스트 56개 파일 전환 + 단위 테스트 2종 보강: 기존 55개 테스트 기대값·픽스처 일괄 전환(`AuthServiceTest` 대소문자 혼합 이메일 포함), `OAuth2ClientTest` 폴백 케이스 2건 추가 및 `SmtpPasswordResetMailSenderTest` 2건 신설.
  - **진행 중 실패·판단 이력**:
    - 사용자 확정 방침(운영 DB·Cloud Run 전면 재생성)에 따라 `V1__init.sql` 2행 주석과 `.github/workflows/deploy-cloudrun.yml`, `.md/docs/DEPLOYMENT_GUIDE.md`까지 예외 없이 전면 전환함.
    - 전수 감사 시 `AuthServiceTest.java`의 대소문자 혼합 픽스처 `"User@Phillog.com"` 1건을 추가 식별해 `"User@Yakieum.com"`으로 즉시 보정함.
    - `:clean` 직후 백그라운드 IntelliJ IDEA JPS 컴파일러의 `build/classes/java/main` 동시 덮어쓰기로 인한 일시 충돌 확인 후, 안정화 상태에서 `checkstyleMain`, `checkstyleTest`, `test`, `jacocoTestReport`, `bootJar` 전 태스크를 `--rerun`으로 재실행해 100% 통과를 검증함.
  - **검증 범위 및 증거**:
    - 전수 감사(`src/`, `.github/`, `build.gradle.kts`, `settings.gradle.kts`, `docker-compose.yml`, `.env.example`, `.env.prod.example`, `Dockerfile`, `.md/docs/DEPLOYMENT_GUIDE.md`): 구 브랜드 잔존 매치 **0건**.
    - Gradle 검증(`checkstyleMain`, `checkstyleTest`, `test`, `jacocoTestReport`, `bootJar` `--rerun`): **BUILD SUCCESSFUL (54s)**.
    - JUnit: **85개 테스트 클래스 / 370개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`), Checkstyle `main`/`test` 위반 **0건**.
    - JaCoCo (`build/reports/jacoco/test/jacocoTestReport.xml`): Line **90.77% (6276/6914)**, Instruction **91.88% (29844/32480)**, Branch **71.33% (2555/3582)**.
    - UTF-8 무결성 검사: 변경·신설 90개 파일(코드·설정·워크플로우·문서) 전체 `BOM=0`, `U+FFFD=0`, `CJK=0`, `DecodeErr=0`.
  - **미실행 사항**: 로컬 `yakieum` PostgreSQL 18 + Redis 7 `prod`(`ddl-auto: validate`) 실기동 스모크 및 `FEATURES.md` 현행화는 후속 `TASK-P16-QA-01`에서 수행함.
