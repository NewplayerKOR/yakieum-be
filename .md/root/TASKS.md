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

- [ ] `TASK-P16-DEV-01` `약이음 (yakieum)` Tier 3 리브랜딩 (1) — Java 루트 패키지 `com.phillog` → `com.yakieum` 346개 파일 전면 이전 및 빌드/메인 클래스 정비
  - **Phase**: Phase 16 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v2.0.0(`5.17`절) 기준에 따라 `build.gradle.kts`(`group = "com.yakieum"`), `settings.gradle.kts`(`rootProject.name = "yakieum-back"`), `src/main/java/com/phillog/**` → `src/main/java/com/yakieum/**`, `src/test/java/com/phillog/**` → `src/test/java/com/yakieum/**` 346개 Java 파일 패키지·import 전면 이전 및 `PhillLogBackApplication` → `YakieumBackApplication` 개명을 수행한다.
  - **완료 기준 (DoD)**:
    - `src/main/java/com/phillog` 및 `src/test/java/com/phillog` 디렉터리 완전 제거, `Dockerfile` JAR 경로 호환 확인.
    - `.\gradlew.bat clean check --no-daemon` 전체 테스트 100% 통과(Checkstyle `main`/`test` 0건).

- [ ] `TASK-P16-DEV-02` `약이음 (yakieum)` Tier 3 리브랜딩 (2) — 설정·Docker·프로퍼티/메트릭(`yakieum.*`)·대외 노출 문자열(`yakieum-back`, `YI-`, `yakieum-intake-`, 메일·OAuth2) 일괄 전환
  - **Phase**: Phase 16 | **담당**: DEV | **우선순위**: P1
  - **목표**: `SRS.md` v2.0.0(`5.17`절) 및 `API_SPEC.md` v2.0.0 기준에 따라 `docker-compose.yml`, `.env.example`, `.env.prod.example`, `application.yaml`(main/test), `@ConfigurationProperties`/`@ConditionalOnProperty` 9종(`phillog.*` → `yakieum.*`), `DrugSyncOrchestrator` 메트릭 4종(`yakieum.*`), `HealthController`(`yakieum-back`), `IntakeExportController`(`yakieum-intake-...`), `ProfileShareService`(`YI-`), `GoogleOAuth2Client`/`KakaoOAuth2Client`(`"약이음 사용자"`), `SmtpPasswordResetMailSender`(`"[약이음] 비밀번호 재설정 안내"` / `약이음(yakieum)`) 및 관련 테스트 기대값을 일괄 전환한다.
  - **완료 기준 (DoD)**:
    - `src/`, `build.gradle.kts`, `settings.gradle.kts`, `docker-compose.yml`, `.env.example`, `Dockerfile` 내 잔존 `phillog`/`phill-log`/`필로그` 0건(운영 Cloud Run/도메인 전환 시점 연동이 필요한 `.github/workflows/deploy-cloudrun.yml`·`DEPLOYMENT_GUIDE.md`는 별도 주석 또는 동기화 확인).
    - `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 84+ 클래스 / 366+ 테스트 100% 통과(Checkstyle 0건).

### [QA / DevOps]

- [ ] `TASK-P16-QA-01` Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 잔존 키워드 전수 감사, 전체 회귀 및 `yakieum` DB 실서버 스모크 검증
  - **Phase**: Phase 16 | **담당**: QA / DevOps | **우선순위**: P1
  - **목표**: `TASK-P16-DEV-01`~`DEV-02` 산출물의 잔존 `phillog`/`phill-log`/`필로그` 0건을 전수 감사하고, 전체 회귀 빌드·신규 `yakieum` PostgreSQL 18 + Redis 7 `prod`(`ddl-auto: validate`) Flyway `V1`~`V5` 기동·실 API 스모크(`/api/health` `yakieum-back`, 초대코드 `YI-`, CSV `yakieum-intake-...`) 검증 완료 후 `FEATURES.md`를 `약이음 (yakieum)` 기준으로 현행화한다.
  - **완료 기준 (DoD)**:
    - 코드/설정 파일 잔존 구 브랜드 키워드 0건 확인.
    - `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` 전체 100% 통과(Checkstyle 0건), 로컬 PostgreSQL 18 `yakieum` DB `prod` 기동·실 API 스모크 통과 및 `FEATURES.md` 갱신.

### [PM]

- [ ] `TASK-P16-PM-02` Phase 16 `약이음 (yakieum)` 리브랜딩 최종 검수, 백엔드·프론트엔드 전체 활성 문서 최종 현행화 및 릴리스 마감
  - **Phase**: Phase 16 | **담당**: PM | **우선순위**: P1
  - **목표**: `TASK-P16-DEV-01`~`DEV-02`, `TASK-P16-QA-01` 완료 산출물을 최종 검수하고 `API_SPEC.md`·`SRS.md`·`README.md`·`FEATURES.md`·`TASKS.md`·`archive/TASKS_PHASE_16.md` 및 `front/.md/docs/*` 전체를 `약이음 (yakieum)` v2.0.0 최종 완료 상태로 동기화한다.

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P16-PM-01` Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 `SRS.md`/`API_SPEC.md` v2.0.0 개정, WBS 할당 및 프론트엔드 문서 동기화 (완료일: 2026-11-25)
  - 핵심 결과: `main`을 `origin/main`(`b2f00dc`, Phase 14~15 반영 완료)으로 최신 동기화하고, 신규 브랜드 `약이음 (yakieum)` Tier 3 전면 리브랜딩 매핑(`com.yakieum`, `YakieumBackApplication`, `yakieum-back`, `yakieum.*`, Docker/DB `yakieum`, 초대코드 `YI-XXXX-XXXX`, 내보내기 `yakieum-intake-...`, 메일·OAuth2 기본 닉네임)을 `SRS.md`/`API_SPEC.md` v2.0.0에 확정 반영한 뒤 Phase 16 WBS 4건(`DEV-01`~`DEV-02`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 3종 동기화를 완료함.
  - 검증 범위: 수정 문서 8종 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_16.md` 보관·`Recent Completions` 5건 제한(`OPEN_BACKLOG=4`) 및 `src/main/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

- [x] `TASK-P15-QA-01` `https://phill-log-api.ttagyulab.com` 실 운영 배포 E2E 스모크·보안·CORS 및 Neon 낱알 카탈로그(25,502건) 적재 검증 (완료일: 2026-11-25)
  - 핵심 결과: 운영 Neon PostgreSQL에 식약처 낱알 카탈로그 **25,502건**을 적재하고 실측 용량(테이블+인덱스 9종 **20 MB**, 전체 DB **29 MB** / 무료 티어 500 MB의 5.8%)을 확인했으며, `https://phill-log-api.ttagyulab.com` 실 운영 환경에서 `/api/health`(200), `/actuator/health`(200 `UP`, 상세 미노출), `/actuator/prometheus`(미인증 401 / 인증 외부 403 차단), `https://phill-log.ttagyulab.com` CORS(`Allow-Credentials: true`, `Content-Disposition` 노출)·비허용 Origin(403), 회원가입·Refresh 쿠키(`Secure; HttpOnly; SameSite=Lax`) 왕복·로테이션, 낱알 식별 검색(`totalElements=7337`, 2회차 Redis 캐시 히트 `987ms -> 450ms`), 임시 QA 계정 탈퇴 정리(잔여 0건)를 최종 검증함.
  - 검증 범위: 실 운영 Cloud Run(`asia-northeast1`) + Neon DB(`V1`~`V5`) + Upstash Redis 라이브 E2E 스모크 통과, `src/main/` 무변경, 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.
  - 원문 링크: [TASKS_PHASE_15.md](archive/TASKS_PHASE_15.md)

- [x] `TASK-P15-OPS-01` GCP Cloud Run · Neon · Upstash · DNS(`ttagyulab.com`) · Vercel 수동 인프라 구축 상세 가이드 작성 (완료일: 2026-11-24)
  - 핵심 결과: 사용자가 직접 콘솔에 접속해 월 $0~$1 수준의 포트폴리오 운영 인프라를 구축할 수 있도록 `.md/docs/DEPLOYMENT_GUIDE.md`(Step 1~10: Neon DB, Upstash TLS Redis, GCP 예산 경보·Artifact Registry 정리 정책·Service Account, Cloud Run 서비스·환경변수, GitHub Secrets, `ttagyulab.com` DNS·SSL 매핑, OAuth2 Redirect URI, 낱알 카탈로그 초기 적재 및 검증 체크리스트)를 작성함.
  - 검증 범위: `.md/docs/DEPLOYMENT_GUIDE.md` UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.
  - 원문 링크: [TASKS_PHASE_15.md](archive/TASKS_PHASE_15.md)

- [x] `TASK-P15-DEV-01` GCP Cloud Run · Neon PostgreSQL · Upstash Redis 호환 백엔드 설정 및 GitHub Actions CD 워크플로우 구축 (완료일: 2026-11-24)
  - 핵심 결과: `application.yaml`(`PORT`, `forward-headers-strategy`, `DB_URL`, HikariCP 서버리스 풀 기본값, `REDIS_SSL_ENABLED`), `Dockerfile`(`PORT` 호환), `.env.prod.example`, `.github/workflows/deploy-cloudrun.yml`(테스트 -> Artifact Registry 푸시 -> Cloud Run 무중단 배포 -> `/api/health` 검증)을 구축함.
  - 검증 범위: `.\gradlew.bat check jacocoTestReport --no-daemon`(전체 84개 클래스 / 366개 테스트 통과, Checkstyle 0건), `docker build` 멀티스테이지 이미지 빌드 성공 및 UTF-8 무결성 확인 완료.
  - 원문 링크: [TASKS_PHASE_15.md](archive/TASKS_PHASE_15.md)

- [x] `TASK-P14-PM-01` Phase 14 식약처 낱알식별 로컬 카탈로그 아키텍처 최종 검수, `SRS.md`/`API_SPEC.md`/`README.md`/`FEATURES.md` 반영 및 프론트엔드 문서 동기화 (완료일: 2026-11-24)
  - 핵심 결과: Phase 14 식약처 `MdcinGrnIdntfcInfoService03` 로컬 카탈로그 동기화·SQL 검색 전환 및 Flyway `V5` 구현 정합성을 최종 검수하고, `SRS.md`/`API_SPEC.md` v1.10.0(`5.16`절·`14.1`절)·`README.md`·`FEATURES.md`·`TASKS.md`·`archive/TASKS_PHASE_14.md` 및 `front/.md/docs/*` 3종을 최종 완료 상태로 동기화함.
  - 검증 범위: `.\gradlew.bat check --no-daemon` 재실행(`84개 클래스 / 366개 테스트 통과`, Checkstyle 0건), 수정 문서 9종 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`OPEN_BACKLOG=0`·`RECENT=5`·`src/main/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_14.md](archive/TASKS_PHASE_14.md)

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
