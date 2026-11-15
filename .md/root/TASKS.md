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

- [ ] `TASK-P07-DEV-03` 서버 업데이트·일시 멈춤 대비 Graceful Shutdown(`20s`), Redis/외부 API 타임아웃 가드 설정 및 오프라인 복약 체크 재전송 호환 검증 테스트 보강
  - 우선순위: P1 | Phase: 07 | 담당: DEV | 선행 조건: `TASK-P07-PM-01`
  - 목표: [SRS.md](../docs/SRS.md) 5.9절 및 [API_SPEC.md](../docs/API_SPEC.md) 9.2절에 따라 백엔드 무중단/우아한 종료 및 외부 의존성 단기 타임아웃 가드를 구성하고, 프론트엔드 오프라인 복약 체크 임시 큐(`Option 2-B`) 재전송 시나리오(`actualTakenAt` 보존, 오프라인 중 `MISSED` 자동 전환된 로그의 `TAKEN`/`SKIPPED` 복구 전이, 동일 상태 중복 재전송 시 `400 INTAKE_INVALID_STATUS_TRANSITION` 및 수량 중복 차감 방지)의 백엔드 계약을 검증·보강한다.
  - 완료 기준 (DoD):
    - `application.yaml`에 `server.shutdown: graceful`, `spring.lifecycle.timeout-per-shutdown-phase: 20s`, `spring.data.redis.connect-timeout: 500ms`, `spring.data.redis.timeout: 1000ms`, 식약처 API 기본 타임아웃(`connect 2000ms / read 3500ms`) 반영 확인
    - 오프라인 큐 재전송 시나리오(과거 `actualTakenAt` 타임스탬프 보존, `MISSED → TAKEN`/`SKIPPED` 전이 및 잔여 수량 1회 차감, 타 기기/직전 요청으로 이미 동일 상태일 때 `400 INTAKE_INVALID_STATUS_TRANSITION` 반환 및 수량 불변) 통합 테스트 통과

### [QA / DevOps]

- [ ] `TASK-P07-QA-01` Phase 07 외부 API 3단계 선택적 조회·DUR 8종 병렬 속도·SWR 폴백·Graceful Shutdown 및 오프라인 큐 재전송 통합 QA 검증
  - 우선순위: P1 | Phase: 07 | 담당: QA / DevOps | 선행 조건: `TASK-P07-DEV-01`, `TASK-P07-DEV-02`, `TASK-P07-DEV-03`
  - 목표: Phase 07 전체 구현 산출물에 대해 3단계 선택적 조회(Tier 1~3 호출 횟수 및 응답 시간), DUR 8종 및 다건 `dur-check` 병렬화, 만료 캐시 SWR 및 외부 장애 폴백, Graceful Shutdown·타임아웃 설정, 오프라인 복약 체크 재전송 호환성 및 전체 회귀 테스트를 종합 검증한다.
  - 완료 기준 (DoD):
    - `./gradlew clean test check --no-daemon` 전체 테스트 클래스·케이스 100% 통과 (실패·오류·건너뜀 0건)
    - 로컬 PostgreSQL·Redis 연동 실서버 기동 상태에서 Tier 1 검색 요약 선캐싱 → Tier 2 다건 `dur-check` 경량 병렬 점검 → Tier 3 상세 지연 로드 및 오프라인 복약 체크 재전송 E2E 스모크 검증 완료

### [PM]

- [ ] `TASK-P07-PM-02` Phase 07 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - 우선순위: P1 | Phase: 07 | 담당: PM | 선행 조건: `TASK-P07-QA-01`
  - 목표: `TASK-P07-DEV-01~03` 및 `TASK-P07-QA-01` 완료 산출물 검수 후 명세-구현 일치 점검, `FEATURES.md`·`README.md` 릴리스 반영, `front/.md/docs/*` 최종 구현 완료 상태 갱신 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 4절 `완료(Resolved)` 전환을 완료한다.
  - 완료 기준 (DoD):
    - `TASKS_PHASE_07.md` 원문 보관 누락 없음 및 `Recent Completions` 5개 제한 준수 확인
    - `FEATURES.md`·`README.md` 및 `front/.md/docs/*` 4종(실존 파일·링크·UTF-8·CJK) 최종 무결성 검증 완료

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P07-DEV-02` 의약품 3단계 선택적 조회(Tier 1 검색 요약 선캐싱 · Tier 2 `dur-check`/등록 경량·다건 병렬화 · Tier 3 상세 지연 로드) 및 만료 캐시 SWR 구현 (완료일: 2026-11-15, GitHub Issue #16)
  - 핵심 결과: `DrugCache`에 경량 요약 판별(`isLightweightSummary()`) 및 부분 갱신(`updateLightweightSummary`) 메서드를 추가하고, `DrugService`에 Tier 1 검색 요약·이미지 선캐싱(`upsertLightweightPermitItem`), Tier 2 경량 동기화(`getOrSyncLightweightDrugByItemSeq`·`getOrSyncLightweightDrugsByItemSeqs`: `findByItemSeqIn` 일괄 조회 + 미캐시 다건 Virtual Threads 동시 병렬 I/O, 장문 허가 상세 XML·`e약은요` 생략), Tier 3 상세 조회 시 경량 요약 지연 로드 및 만료 캐시 즉시 반환 + 백그라운드 Virtual Thread 비동기 SWR(`inFlightSwrItemSeqs` 중복 방지)을 구현함. `MedicationService.createMedication`·`checkDurSafety`를 Tier 2 경량·다건 병렬 메서드로 전환함.
  - 검증 범위: `DrugServiceTest` 3건(Tier 1 선캐싱→Tier 3 지연 로드 시 `resolveMissingImageFromPermitList` 중복 이미지 조회 생략, Tier 2 다건 후보 일괄 캐시+미캐시 동시 병렬화 및 상세 XML·`e약은요` 미호출, Tier 3 만료 캐시 즉시 반환+백그라운드 SWR 갱신 및 In-Flight 중복 방지) 및 `MedicationServiceTest` Tier 2 위임 검증 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 44개 테스트 클래스 206개 케이스 100% 통과(통과 206, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_07.md](archive/TASKS_PHASE_07.md)

- [x] `TASK-P07-DEV-01` 식약처 OpenAPI `JdkClientHttpRequestFactory` 커넥션 풀 전환, `MfdsDurClient` 8종 완전 병렬화·부분 폴백 및 `numOfRows` 차등 경량화 구현 (완료일: 2026-11-15, GitHub Issue #14)
  - 핵심 결과: `MfdsResponseSupport.createRestClientBuilder`를 `java.net.http.HttpClient`(`HTTP_2` + Keep-Alive 커넥션 풀) 기반 `JdkClientHttpRequestFactory`(`connect 2000ms / read 3500ms`)로 전환하고, `MfdsDurClient.fetchSafetyBundleByItemSeq`의 8종 DUR 오퍼레이션 직렬 호출을 Virtual Threads(`Executors.newVirtualThreadPerTaskExecutor()`) 동시 병렬 호출로 전환함. 병용금기(`numOfRows=100`)와 단일 품목 규칙 7종(`numOfRows=10`) 차등 요청 및 1~7종 실패 시 성공 항목만 보존하는 부분 폴백(8종 전원 실패 시에만 `DRUG_EXTERNAL_API_ERROR` 예외)을 구현함.
  - 검증 범위: `MfdsResponseSupportTest` 타임아웃·팩토리 검증 1건 및 `MfdsDurClientTest` `CountDownLatch(8)` 동시 병렬·차등 `numOfRows`·부분 폴백·전원 실패 검증 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 44개 테스트 클래스 203개 케이스 100% 통과(통과 203, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_07.md](archive/TASKS_PHASE_07.md)

- [x] `TASK-P07-PM-01` Phase 07 오프라인·서버 장애 가용성(`Option 2-A + 2-B`) 및 식약처 외부 OpenAPI 3단계 선택적 조회·병렬화(`Option 3-A`) 기획, `SRS`/`API_SPEC` v1.3.0 개정, WBS 할당 및 프론트 문서 동기화 (완료일: 2026-11-15)
  - 핵심 결과: 네트워크 단절·서버 업데이트/일시 멈춤 대비 가용성 아키텍처(백엔드 Graceful Shutdown `20s`·Redis/외부 API 단기 타임아웃·만료 캐시 SWR, 프론트엔드 `status=0`/`502~504` 세션 보존·`sw.js` App Shell·조회 스냅샷 및 오프라인 복약 체크 임시 큐잉 `Option 2-B`)와 식약처 OpenAPI 속도·경량화 아키텍처(`Option 3-A`: `JdkClientHttpRequestFactory` 커넥션 풀, DUR 8종 Virtual Threads 동시 병렬화 및 `numOfRows` `100` vs `10` 경량화, Tier 1 검색 요약·이미지 선캐싱 → Tier 2 `dur-check`/약물 등록 시 장문 XML·`e약은요` 생략 및 다건 후보 일괄 병렬화 → Tier 3 상세 본문 지연 로드)를 `SRS.md` v1.3.0 및 `API_SPEC.md` v1.3.0에 확정 반영하고, Phase 07 WBS(`DEV-01~03`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 4종 동기화를 완료함.
  - 검증 범위: 백엔드·프론트엔드 관련 문서 UTF-8 인코딩·CJK/치환문자 0건·링크 실존 검증, 양방향 `API_SPEC.md` 39개 엔드포인트·참조 치환 3줄 외 100% 일치, `TASKS_PHASE_07.md` 보관 및 `Recent Completions` 5건 유지, 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_07.md](archive/TASKS_PHASE_07.md)

- [x] `TASK-P06-PM-02` Phase 06 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 `BACKEND_RECOMMENDATIONS.md` 최종 동기화 (완료일: 2026-11-14)
  - 핵심 결과: Phase 06 구현(`DEV-01~03`)·QA(`QA-01`, `44개 클래스 / 200개 케이스` 통과) 산출물과 `SRS.md`·`API_SPEC.md`(v1.2.0, 39개 엔드포인트) 일치 검수(그룹 필터 시 `activePeersPool` 비필터 유지, `WebPushPayload.data`의 `intakeLogIds`·`count`·`groupName` 상시 포함 및 스누즈 태그 `intake-snooze-group-{repId}-{maxSnoozeCount}` 정밀 반영)를 마치고 `예정`/`대기` 임시 문구를 제거함. `FEATURES.md` 기능 카탈로그·`2026-11-14` 로그 및 `README.md` Roadmap을 최신화하고, `front/.md/docs/*` 4종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`, `BACKEND_RECOMMENDATIONS.md` `완료(Resolved)`)을 최종 구현 완료 상태로 동기화함.
  - 검증 범위: 백엔드·프론트엔드 관련 문서 10종 UTF-8 인코딩·CJK/치환문자 0건·링크 실존 검증, 양방향 `API_SPEC.md` 39개 엔드포인트·참조 치환 3줄 외 완전 일치, `FEATURES.md` Java 소스 파일 실존, `TASKS_PHASE_06.md` 6건 보관 및 `Recent Completions` 5건 유지, 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)

- [x] `TASK-P06-QA-01` Phase 06 약물 그룹화·묶음 Web Push·일괄 스케줄 등록 E2E 회귀 및 DB 호환 검증 (완료일: 2026-11-14)
  - 핵심 결과: `Phase06GroupBundleBatchIntegrationTest` 3개 통합 시나리오를 신설하여 `.\gradlew.bat clean test check --no-daemon` 전체 **44개 테스트 클래스 / 200개 케이스 100% 통과**(실패·오류·건너뜀 0건)를 확인함.
  - 검증 범위: Phase 05 복제 PostgreSQL(`phillog_qa_p06`, `medications` 33건) `ddl-auto=update` 무손실 마이그레이션 기동(3.498초)·라이브 HTTP E2E 스모크 및 기본 로컬 `phillog` DB(`medications` 33건 유지) `bootRun` 무오류 기동(3.589초, `/api/health` 200) 검증 완료함.
  - 원문 링크: [TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
- [Phase 03 완료 보관 기록 (TASKS_PHASE_03.md)](archive/TASKS_PHASE_03.md)
- [Phase 04 완료 보관 기록 (TASKS_PHASE_04.md)](archive/TASKS_PHASE_04.md)
- [Phase 05 완료 보관 기록 (TASKS_PHASE_05.md)](archive/TASKS_PHASE_05.md)
- [Phase 06 완료 보관 기록 (TASKS_PHASE_06.md)](archive/TASKS_PHASE_06.md)
- [Phase 07 완료 보관 기록 (TASKS_PHASE_07.md)](archive/TASKS_PHASE_07.md)
