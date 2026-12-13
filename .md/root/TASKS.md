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

현재 진행 중인 작업 없음.

---

## 2. Backlog (대기 중인 작업)

현재 대기 중인 작업 없음.

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P22-QA-01` 운영 Neon PostgreSQL 80.2 CU-hours 과다 소진 원인 실측 규명, Secret Manager 긴급 복구(`SCHEDULING_ENABLED=false`) 및 `prod` 프로파일 서버리스 절전 Fail-Safe 하드닝 (완료일: 2026-12-13)
  - 핵심 결과: 운영 GCP(`phill-log-prod`) 포렌식으로 Secret Manager(`phill-log-secrets-key`)의 `SCHEDULING_ENABLED=true`로 인해 내장 `@Scheduled`(`[scheduling-*]`)가 Smart Gate를 우회해 매분 Neon DB를 직타하던 근본 원인을 100% 확정하고, Secret Manager `v9`(`SCHEDULING_ENABLED=false`, `DB_POOL_IDLE_TIMEOUT_MS=30000`)·로컬 `.env.prod` 즉시 복구 및 `application.yaml` `prod` 프로파일 Fail-Safe 기본값·`.env.prod.example`·`DEPLOYMENT_GUIDE.md`·`YakieumBackApplicationTests` 회귀 테스트·`SmtpMailPropertiesImportIntegrationTest` 로컬 `.env` 격리를 반영함.
  - 검증 범위: 로컬 Gradle 회귀(**103개 클래스 / 467개 테스트 100% 통과**, Checkstyle `main`/`test` 0건, JaCoCo Line `91.53%` / Instruction `92.69%` / Branch `72.60%`, `bootJar` `94.74 MB`), GitHub Actions `deploy-cloudrun.yml` Run `#49081989105`(`5f3ba06`) 성공, 운영 Cloud Run 새 리비전 `yakieum-back-00019-q2h`(트래픽 100%)에서 `/api/health` 200·2회 연속 분 경계 `/tick` 200(`91ms`)·기동 후 에러 `0건`·전 리비전 `[scheduling-*]` `0건` 실증 완료.
  - 원문 링크: [TASKS_PHASE_22.md](archive/TASKS_PHASE_22.md)

- [x] `TASK-P21-QA-02` Phase 21 개선 후 After 정량 재측정, 전체 회귀 검증 및 포트폴리오 벤치마크 리포트(`.md/docs/PERFORMANCE_BENCHMARK.md`)·`README.md` 요약 반영 (완료일: 2026-12-04)
  - 핵심 결과: Before 원시 결과 15개 파일(`results/`) SHA-256 100% 불변 및 `src/` 무변경 상태에서 `DEV-01`~`DEV-04` After 실측 완료 — ① `DEV-04` 앱 자체 실 식약처 256/256페이지(고유 25,517건, `HTTP 403` 0건) `13.14초` 자동 동기화, ② `DEV-02` `SELECT count(*)` 0회(`Q1` 2→1회·`Q2` 3→2회·0건 시 `LIMIT 1` `0.022ms` 75×, `C=10` 캐시 미스 `p95 50.32→25.47ms` `-49.4%`·RPS `+36.4%`), ③ `DEV-01` `pool=45` 3개 시나리오 5/5라운드 정합성 100%(중복 전이·Lost Update·중복 알림·데드락 0건), ④ `DEV-03` 운영 `pool=5` 10스레드 벽시계 `30,076.52ms → 평균 73.63ms`(408.5×)·`500`/타임아웃/알림 유실 0건 달성 후 `.md/docs/PERFORMANCE_BENCHMARK.md` 최종 확정 및 `README.md` 정량 요약 표 반영.
  - 검증 범위: 독립 `.\gradlew.bat clean checkstyleMain --rerun checkstyleTest --rerun test --rerun check jacocoTestReport --rerun bootJar --rerun --no-daemon`(**103개 클래스 / 466개 테스트 100% 통과**, Checkstyle `main`/`test` 0건, JaCoCo Line `91.55%` / Instruction `92.71%` / Branch `72.60%`, `bootJar` `94.74 MB`), 격리 DB `yakieum_bench_p21_after` 삭제(`REMAINING_BENCH_DBS=0`)·Redis `DBSIZE=0`·Before 15파일 SHA-256 불변·문서 UTF-8(No BOM)/`U+FFFD=0`/`CJK=0`/시크릿 미노출 검증 완료.
  - 원문 링크: [TASKS_PHASE_21.md](archive/TASKS_PHASE_21.md)

- [x] `TASK-P21-DEV-04` `MfdsPillIdentificationClient` Base64 `serviceKey` URL 인코딩(`+`/`/`/`=`) 누락 수정 및 타 식약처 클라이언트 점검 (완료일: 2026-12-04)
  - 핵심 결과: `MfdsResponseSupport.normalizeServiceKey()`를 `UriUtils.decode` 기반으로 전환해 리터럴 `+` 공백 변조를 방지하고, `MfdsPillIdentificationClient`의 `buildIdentifyUri`·`buildPageUri`를 URI 템플릿 변수 확장(`.encode().buildAndExpand(...)`, `Type.URI`)으로 수정해 Encoding/Decoding 키 모두 정확히 1회 RFC 3986 퍼센트 인코딩(`%2B`/`%2F`/`%3D`)되도록 개선하며, 타 식약처 `@HttpExchange` 클라이언트 3종(`Permit`/`EasyDrug`/`DUR`)까지 회귀 테스트를 보강함.
  - 검증 범위: `.\gradlew.bat clean check jacocoTestReport bootJar` — JUnit **103개 클래스 / 466개 테스트 100% 통과**, Checkstyle `main`/`test` 0건, JaCoCo Line `91.55%` / Instruction `92.71%` / Branch `72.60%`, `bootJar`(`94.74 MB`), 변경 파일 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0` 확인(실 `apis.data.go.kr` 기동 동기화 확인은 `TASK-P21-QA-02` 인계).
  - 원문 링크: [TASKS_PHASE_21.md](archive/TASKS_PHASE_21.md)

- [x] `TASK-P21-DEV-03` `HikariCP(pool=5)` 환경 `WebPushEventListener(AFTER_COMMIT)` → `NotificationHistoryService.recordNotifications(REQUIRES_NEW)` 커넥션 풀 Self-Deadlock 해소 (완료일: 2026-12-04)
  - 핵심 결과: `WebPushNotificationService.sendToUsersAsync()`의 DB 조회·인앱 이력 적재를 Virtual Thread(`notificationExecutor`)로 완전 이관하고, `TransactionInterceptor` 바깥 AOP Advisor(`WebPushDispatchAwaitAdvisor`, `Order: LOWEST_PRECEDENCE - 10`, `@AwaitWebPushDispatch`)에서 외부 커넥션 반납(`cleanupAfterCompletion`) 이후에만 `awaitDispatchTimeoutMs`를 대기하도록 분리해 `DB_POOL_MAX_SIZE=5` 20스레드 동시 복약 체크 회귀 테스트(`WebPushPoolDeadlockRegressionIntegrationTest`) 20/20 성공·타임아웃 `0건`·알림 유실 `0건`을 달성함.
  - 검증 범위: `.\gradlew.bat clean check jacocoTestReport bootJar` — JUnit **103개 클래스 / 466개 테스트 100% 통과**, Checkstyle `main`/`test` 0건, JaCoCo Line `91.55%` / Instruction `92.71%` / Branch `72.60%`, `bootJar`(`94.74 MB`)(로컬 PostgreSQL 18 `pool=5` 실구동 After 재측정은 `TASK-P21-QA-02` 인계).
  - 원문 링크: [TASKS_PHASE_21.md](archive/TASKS_PHASE_21.md)

- [x] `TASK-P21-DEV-02` 낱알 식별 검색(`PillIdentificationService`) 캐시 미스 시 매 요청 `SELECT COUNT(*)` 풀카운트 제거 (완료일: 2026-12-04)
  - 핵심 결과: `PillIdentificationItemRepository`에 `SELECT 1 FROM pill_identification_items LIMIT 1` 기반 `existsAnyItem()`을 도입하고 `PillIdentificationService`에서 매칭 결과(`totalElements > 0`) 시 존재 확인 쿼리 자체를 생략하며 0건일 때와 `PillIdentificationSyncService.triggerAsyncSyncIfEmpty()`에서만 `existsAnyItem()`을 사용하도록 교체해 전체 행 `SELECT COUNT(*)`를 완전 제거함.
  - 검증 범위: `.\gradlew.bat clean check jacocoTestReport bootJar` — JUnit **103개 클래스 / 466개 테스트 100% 통과**(`PillIdentificationServiceTest` 9/9, `PillIdentificationSyncServiceTest` 5/5, `Phase14*` 6/6 통과), Checkstyle `main`/`test` 0건, JaCoCo Line `91.55%` / Instruction `92.71%` / Branch `72.60%`(PostgreSQL 25,513건 SQL/레이턴시 After 재측정은 `TASK-P21-QA-02` 인계).
  - 원문 링크: [TASKS_PHASE_21.md](archive/TASKS_PHASE_21.md)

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
- [Phase 19 완료 보관 기록 (TASKS_PHASE_19.md)](archive/TASKS_PHASE_19.md)
- [Phase 20 완료 보관 기록 (TASKS_PHASE_20.md)](archive/TASKS_PHASE_20.md)
- [Phase 21 완료 보관 기록 (TASKS_PHASE_21.md)](archive/TASKS_PHASE_21.md)
- [Phase 22 완료 보관 기록 (TASKS_PHASE_22.md)](archive/TASKS_PHASE_22.md)
