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

---

- [x] `TASK-P16-QA-01` Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 잔존 키워드 전수 감사, 전체 회귀 및 `yakieum` DB 실서버 스모크 검증
  - **Phase**: Phase 16
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-26
  - **관련 브랜치**: `qa/task-p16-qa-01`
  - **목표**: `TASK-P16-DEV-01`~`DEV-02` 산출물의 잔존 `phillog`/`phill-log`/`필로그` 0건을 전수 감사하고, 전체 회귀 빌드·신규 `yakieum` PostgreSQL 18 + Redis 7 `prod`(`ddl-auto: validate`) Flyway `V1`~`V5` 기동·실 API 스모크(`/api/health` `yakieum-back`, 초대코드 `YI-`, CSV `yakieum-intake-...`) 검증 완료 후 `FEATURES.md`를 `약이음 (yakieum)` 기준으로 현행화한다.
  - **완료 기준 (DoD)**:
    - 코드/설정 파일 잔존 구 브랜드 키워드 0건 확인.
    - `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` 전체 100% 통과(Checkstyle 0건), 로컬 PostgreSQL 18 `yakieum` DB `prod` 기동·실 API 스모크 통과 및 `FEATURES.md` 갱신.
  - **실제 결과**:
    - 잔존 구 브랜드 키워드 전수 감사: `src/`, `.github/`, `config/`, `build.gradle.kts`, `settings.gradle.kts`, `docker-compose.yml`, `.env.example`, `.env.prod.example`, `Dockerfile`, `.md/docs/DEPLOYMENT_GUIDE.md` 총 **365개 파일** 스캔 결과 `phillog`/`phill-log`/`필로그`/`PL-` 매치 **0건** 확인.
    - 전체 Gradle 회귀 및 `bootJar` 빌드 검증: JUnit **85개 클래스 / 370개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`), Checkstyle `main`/`test` **0건**, JaCoCo Line **90.77% (6276/6914)** / Instruction **91.88% (29844/32480)** / Branch **71.33% (2555/3582)**, `yakieum-back-0.0.1-SNAPSHOT.jar`(86.76 MB, `Start-Class: com.yakieum.YakieumBackApplication`, `Implementation-Title: yakieum-back`) 검증 완료.
    - 로컬 PostgreSQL 18 신규 `yakieum` DB + Redis 7 `prod`(`ddl-auto: validate`) 기동 및 실 API 스모크 검증:
      - Flyway `V1`~`V5` 클린 적용(`public` 테이블 15개, `pill_identification_items` `pg_trgm` GIN 인덱스 5종).
      - `GET /api/health` → `200 OK` (`"service": "yakieum-back"`, `"status": "UP"`).
      - `GET /actuator/health` → `200 OK` (`{"groups":["liveness","readiness"],"status":"UP"}`, `show-details: never` 상세 미노출).
      - `GET /actuator/prometheus` → `200 OK` (`application="yakieum-back"` 태그 확인).
      - `POST /api/v1/auth/signup` → `201 Created`, 기본 `SELF` 프로필 생성 후 `POST /api/v1/profiles/1/shares/invite` → `201 Created` (`YI-973W-VR6X`, `^YI-[A-Z0-9]{4}-[A-Z0-9]{4}$` 일치).
      - `GET /api/v1/profiles/1/intake-logs/export?format=CSV` / `JSON` → `200 OK`, `Content-Disposition: attachment; filename="yakieum-intake-1-2026-11-26_2026-11-26.{csv|json}"`.
      - `DELETE /api/v1/users/me` → `200 OK`, 잔여 사용자 `0`건 정리 완료.
    - `FEATURES.md` 기능 카탈로그(`yakieum-back`, `YI-XXXX-XXXX`, `yakieum-intake-...`) 및 Changelog 현행화 완료.
  - **진행 중 실패·판단 이력**:
    - 최초 `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` 실행 시 `DEV-01`·`DEV-02`와 동일하게 백그라운드 IntelliJ IDEA JPS 자동 컴파일러가 `:clean` 직후 `build/classes/java/main`을 동시 덮어써 `:compileTestJava`에서 `NoSuchFileException`이 발생함. `compileJava compileTestJava` 안정화 후 `checkstyleMain`, `checkstyleTest`, `test`, `jacocoTestReport`, `bootJar` 전 태스크를 `--rerun`으로 재실행해 100% 통과를 검증함.
    - 로컬 `yakieum-postgres` 컨테이너가 기존 `.env`의 `phillog` DB로 초기화되어 있어, 기존 로컬 데이터를 보존하면서 신규 `yakieum` 데이터베이스를 별도 생성(`CREATE DATABASE yakieum`)해 Flyway `V1`~`V5` 클린 마이그레이션과 `prod` 실서버 스모크를 검증함.
  - **검증 범위 및 증거**:
    - 전수 감사 365개 파일 `RESIDUAL_MATCHES=0`, JUnit `85개 클래스 / 370개 테스트` 100% 통과, Checkstyle 0건, JaCoCo Line `90.77%`, `bootJar` 86.76 MB, 로컬 신규 `yakieum` DB + Redis 7 `prod` 스모크 통과(`users=0`), `src/main/` 무변경, 수정 문서 3종(`FEATURES.md`, `TASKS.md`, `TASKS_PHASE_16.md`) UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.
  - **미실행 사항**: `README.md`·`front/.md/docs/*` 최종 동기화 및 Phase 16 릴리스 마감은 후속 `TASK-P16-PM-02`에서 수행함.

---

- [x] `TASK-P16-PM-02` Phase 16 `약이음 (yakieum)` 리브랜딩 최종 검수, 백엔드·프론트엔드 전체 활성 문서 최종 현행화 및 릴리스 마감
  - **Phase**: Phase 16
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-26
  - **목표**: `TASK-P16-DEV-01`~`DEV-02`, `TASK-P16-QA-01` 완료 산출물을 최종 검수하고 `API_SPEC.md`·`SRS.md`·`README.md`·`AGENTS.md`·`FEATURES.md`·`REBRANDING_YAKIEUM_GUIDE.md`·`TASKS.md`·`archive/TASKS_PHASE_16.md` 및 `front/.md/docs/*` 전체를 `약이음 (yakieum)` v2.0.0 최종 완료 상태로 동기화한다.
  - **완료 기준 (DoD)**:
    - `com.yakieum` 패키지 구조(`com/phillog` 완전 제거), 20개 컨트롤러 64개 API·33개 `ErrorCode` 보존, 코드·설정·워크플로우·배포 가이드 잔존 구 브랜드 0건 및 전체 Gradle 회귀 테스트 100% 통과를 독립 재확인한다.
    - 백엔드 및 프론트엔드 전체 활성 문서(`SRS.md`, `API_SPEC.md`, `README.md`, `AGENTS.md`, `FEATURES.md`, `REBRANDING_YAKIEUM_GUIDE.md`, `TASKS.md`, `TASKS_PHASE_16.md`, `front/.md/docs/*`)가 `약이음 (yakieum)` v2.0.0 완료 상태로 동기화되며 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 및 `REBRANDING_YAKIEUM_GUIDE.md` 정합성·`TASKS.md` `OPEN_BACKLOG=0`/`RECENT=5`·`src/main/` 무변경 기준을 통과한다.
  - **실제 결과**:
    - 코드·인프라 최종 감사: 구 `com/phillog` 디렉터리 완전 제거(`old_main=False`, `old_test=False`), `com.yakieum` 총 347개 Java 파일(`main` 262 / `test` 85), 20개 컨트롤러 64개 API·33개 `ErrorCode` 보존, 코드·설정·워크플로우·배포 가이드 365개 파일 잔존 구 브랜드 키워드 **0건**, 핵심 브랜드 식별자 14종(`com.yakieum`, `yakieum-back`, `YakieumBackApplication`, `YI-`, `yakieum-intake-`, `"약이음 사용자"`, `"[약이음] 비밀번호 재설정 안내"`, `yakieum.mfds.api.duration`, `yakieum-postgres`, `CLOUD_RUN_SERVICE: yakieum-back` 등) 및 `bootJar`(`yakieum-back-0.0.1-SNAPSHOT.jar`, 86.76 MB) 일치 확인 완료.
    - 백엔드 활성 문서 최종 현행화: `SRS.md`(v2.0.0 완료, 패키지 트리·엔티티 패키지 `com.yakieum.domain.*`·`yakieum-intake-`·`5.17`절 완료 갱신), `API_SPEC.md`(v2.0.0 완료, `yakieum-back`·`com.yakieum.domain.*`·`user@yakieum.com`·`YI-9F8A-2C4B`·`yakieum-intake-`), `README.md`(제목·개요·Phase 16 완료·`docker build -t yakieum-back:latest`·Flyway `V1`~`V5`·`yakieum.*` 메트릭), `AGENTS.md`(프로젝트명 `약이음 (yakieum)`), `REBRANDING_YAKIEUM_GUIDE.md`(Phase 16 완료 반영), `FEATURES.md`(Changelog 추가), `TASKS.md`(`OPEN_BACKLOG=0`, `RECENT=5`) 및 `archive/TASKS_PHASE_16.md` 최종 갱신 완료.
    - 프론트엔드 전달 문서 최종 동기화: `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW,REBRANDING_YAKIEUM_GUIDE}.md` 4종 전체를 `약이음 (yakieum)` v2.0.0 완료 상태로 동기화(`YI-XXXX-XXXX`, `yakieum-back`, `yakieum-last-user`, `yakieum-offline-intake-queue`, `CORS_ALLOWED_ORIGINS` 안내 현행화).
  - **검증 범위 및 증거**:
    - PM 독립 재검증 명령(JDK 25, 대상 커밋 `c2b7a1a`): `.\gradlew.bat checkstyleMain --rerun checkstyleTest --rerun test --rerun jacocoTestReport --rerun --no-daemon` → **BUILD SUCCESSFUL (50s)**.
    - JUnit(`build/test-results/test/TEST-*.xml`): **85개 클래스 / 370개 테스트 100% 통과** (`failures=0`, `errors=0`, `skipped=0`), Checkstyle `main`/`test` 위반 **0건**, JaCoCo(`build/reports/jacoco/test/jacocoTestReport.xml`): Line **90.70% (6271/6914)**, Instruction **91.83% (29827/32480)**, Branch **71.33% (2555/3582)**.
    - 문서 무결성 검증: 백엔드·프론트엔드 활성 문서 12종 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md` 참조 치환 3줄(`API_SPEC_DIFF_LINES=6`) 외 100% 일치, 양방향 `REBRANDING_YAKIEUM_GUIDE.md` 100% 일치, 활성 명세(`README.md`, `AGENTS.md`, `API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`, `DEPLOYMENT_GUIDE.md`) 잔존 구 브랜드 키워드 0건, `TASKS.md` `OPEN_BACKLOG=0`/`RECENT=5`, 과거 아카이브 `TASKS_PHASE_01`~`15` 및 제품 소스 코드(`src/`) 무변경 확인 완료.
  - **미실행 사항**: 운영 Cloud Run(`yakieum-back`)·Neon·커스텀 도메인(`yakieum-api.ttagyulab.com`, `yakieum.ttagyulab.com`) 및 프론트엔드 리브랜딩 배포 전환은 별도 운영 전환 시점에 수행함.
