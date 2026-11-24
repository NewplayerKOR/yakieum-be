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

(현재 대기 중인 DEV 작업 없음)

### [QA / DevOps]

- [ ] `TASK-P15-QA-01` (Phase 15 / QA / DevOps / P1) `https://phill-log-api.ttagyulab.com` 실 운영 배포 E2E 스모크 및 보안·CORS 검증
  - 목표: 사용자가 GCP Cloud Run·Neon·Upstash·도메인 인프라를 구축하고 첫 배포를 완료한 뒤, 운영 API 헬스체크·TLS·Actuator 차단(`403`)·Vercel CORS/Same-Site 쿠키·Flyway `V1`~`V5` 및 식약처 낱알 카탈로그 적재를 최종 검증한다.
  - 선행 조건: `TASK-P15-DEV-01`, `TASK-P15-OPS-01` 완료 및 사용자 수동 인프라 구축 완료.
  - 완료 기준(DoD): `/api/health` 200, `/actuator/health` `UP`(상세 미노출), `/actuator/prometheus` 외부 403 차단, `phill-log.ttagyulab.com` CORS/로그인 쿠키 왕복 및 Neon DB 스키마·낱알 카탈로그 정상 동작 확인.

### [PM]

(현재 대기 중인 PM 작업 없음)

---

## 3. Recent Completions (최근 완료 요약)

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

- [x] `TASK-P14-QA-01` Phase 14 식약처 낱알식별 `Service03` 로컬 카탈로그 동기화·검색 및 Flyway `V5` 통합 E2E QA 검증 (완료일: 2026-11-24)
  - 핵심 결과: 독립 QA 통합 E2E 테스트(`Phase14QaEndToEndVerificationTest`)를 신설하여 4종 외형 조건 조합·`colorClass2` 매칭·LIKE 와일드카드(`%`/`_`) 이스케이프·Redis 6시간 캐시 Hit, 병렬 동기화 부분 실패 내성 및 재동기화 멱등 Upsert, 빈 카탈로그 폴백 시 캐시 미저장·외부 장애 `502`·입력 경계 `400`을 교차 검증하고, PostgreSQL 18 신규 DB(`V1`~`V5`, GIN 인덱스 5종)·기존 `phillog` DB(`V5` 증분) `prod`(`ddl-auto: validate`) 기동 및 실 식약처 `MdcinGrnIdntfcInfoService03` 25,502건 동기화·실 API 검색 라이브 스모크와 `FEATURES.md` 갱신을 완료함.
  - 검증 범위: 전체 84개 클래스 / 366개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.34%` / Instruction `91.49%`), PostgreSQL 18 + Redis 7 `prod` Flyway `V1`~`V5` 기동·실 식약처 낱알 검색 스모크 통과(임시 DB 정리·잔여 임시 유저 0건), `src/main/` 무변경 및 UTF-8 무결성 확인.
  - 원문 링크: [TASKS_PHASE_14.md](archive/TASKS_PHASE_14.md)

- [x] `TASK-P14-DEV-02` 식약처 낱알 마스터(약 25,519건) Virtual Threads 병렬 동기화 및 로컬 DB SQL 기반 `GET /api/v1/drugs/identify` 검색 전환 (완료일: 2026-11-24)
  - 핵심 결과: `PillIdentificationSyncService`(Virtual Threads + `Semaphore` 병렬 수집, 배치 Upsert, Redis 분산 락·Fail-Open, 기동 시 빈 카탈로그 비동기 적재, 매일 04:00 KST 정기 갱신)를 구현하고, 실연동 모드(`MFDS_PILL_ID_ENABLED=true`)에서 `PillIdentificationService`가 로컬 DB `Specification` 기반 4종 조건(`shape`, `color`=`colorClass1`/`colorClass2`, `printFront`, `printBack`) 대소문자 무관 부분 일치 및 페이징 검색을 수행하도록 전환함(기존 API 계약·Redis 6시간 캐시·Mock 모드 하위 호환 유지).
  - 검증 범위: `PillIdentificationSyncServiceTest`, `Phase14PillCatalogIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 83개 클래스 / 363개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.41%` / Instruction `91.54%`, UTF-8 무결성 확인).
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
