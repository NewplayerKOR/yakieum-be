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

### [PM]

- [ ] `TASK-P05-PM-02` Phase 05 다중 식약처 API · DUR 고도화 완료 검수 및 `FEATURES.md` 릴리스 반영
  - 우선순위: P1 | Phase: 05 | 담당: PM | 선행 조건: `TASK-P05-QA-01`
  - 목표: `TASK-P05-DEV-01~03` 및 `TASK-P05-QA-01` 완료 후 실응답 JSON 구조 보완 여부, 37개 API 명세 정합성, `FEATURES.md` 기능 목록/파일 경로 최신화 및 `front/.md/docs/*` 최종 구현 상태 배지 정리를 수행한다.
  - 완료 기준 (DoD):
    - `TASKS_PHASE_05.md` 원문 보관 누락 없음 및 `Recent Completions` 5개 제한 준수 확인
    - `FEATURES.md`에 Phase 05 신규/확장 기능(`Profile.pregnantOrNursing`, 허가정보+DUR 하이브리드 연동, `POST .../dur-check`) 반영 및 모든 파일 링크 실존 검증
    - `README.md` Phase 05 로드맵 `(완료)` 전환 및 `front/.md/docs/*` 최종 동기화 완료

### [QA / DevOps]

- [ ] `TASK-P05-QA-01` 다중 식약처 OpenAPI 통합 검색·DUR 교차검증·임부금기·사전체크 E2E 회귀 검증
  - 우선순위: P0 | Phase: 05 | 담당: QA_DEVOPS | 선행 조건: `TASK-P05-DEV-03`
  - 목표: 전문의약품(허가정보 전용) 검색/상세 동기화, 일반의약품(`e약은요`+허가정보 하이브리드), `pregnantOrNursing=true` 임부금기 `DANGER` 판정, 활성 약물 간 병용금기/효능군중복, 다건 `dur-check` API 및 의사·약사 상담 문구 노출을 통합 테스트로 검증한다.
  - 완료 기준 (DoD):
    - 신규 통합 QA 테스트 추가 및 `.\gradlew.bat clean test check --no-daemon` 100% 통과(실패·건너뜀 0건)
    - 가능 시 로컬 Docker + 실제 API Key 기반 스모크 테스트로 `items` 응답 구조 실측 결과 기록

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P05-DEV-05` 식약처 OpenAPI 비표준 게이트웨이 JSON 응답의 빈 결과(`404 DRUG_NOT_FOUND`) 오분류 방지 방어 강화 (완료일: 2026-11-13, GitHub Issue #8)
  - 핵심 결과: `MfdsResponseSupport.isNoDataOrValidateEnvelope` 공용 검증 헬퍼를 도입해 `resultCode="03"`만 정상 빈 결과로 허용하고 `header`·`body` 동시 누락, `resultCode` 누락, `body` 누락 등 비표준 JSON 응답을 `502 DRUG_EXTERNAL_API_ERROR`로 격리함. `MfdsEasyDrugClient.validateApiResponse`의 중복 검증을 해당 공용 헬퍼로 통합했으며, `DrugService.getOrSyncDrugCacheByItemSeq`가 외부 API 실패/미존재 시 `upsertDurCache`를 먼저 실행하지 않도록 순서를 정비해 불필요한 시퀀스 소비·롤백을 차단함.
  - 검증 범위: `MfdsResponseSupportTest`, `MfdsEasyDrugClientTest`, `DrugServiceTest` 비표준 JSON 및 DUR 미저장 검증 케이스 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 42개 테스트 클래스 179개 케이스 100% 통과(통과 179, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P05-DEV-04` 기존 데이터 보유 PostgreSQL DB(`phillog`) `NOT NULL` 컬럼 `ddl-auto: update` 누락 HTTP 500 결함 수정 (완료일: 2026-11-13, GitHub Issue #7)
  - 핵심 결과: `Profile.pregnantOrNursing`(`@ColumnDefault("false")`) 및 `DrugCache.dataSource`(`@ColumnDefault("'EASY_DRUG'")`)에 DB `DEFAULT` 제약을 추가해 기존 행이 존재하는 PostgreSQL DB에서도 Hibernate `ddl-auto: update`가 `ALTER TABLE ... ADD COLUMN ... DEFAULT ... NOT NULL`을 경고 없이 무중단 적용하도록 수정함.
  - 검증 범위: 수정 전 `phillog` 복제본(`phillog_repro`)에서 DDL 오류 및 `POST /api/v1/auth/signup` 500 재현 후, 수정본으로 복제 DB 및 실제 Docker `phillog`(`profiles` 40행·`drug_caches` 9행 보존) 기동 시 DDL 경고 0건·기본값 백필·회원가입/프로필/의약품 API 정상 응답 및 `DomainEntityMappingTest` Native `INSERT` 테스트 포함 전체 42개 테스트 클래스 179개 케이스 100% 통과 확인 완료.
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P05-DEV-03` 검색 필터 확장, `POST .../medications/dur-check` 일괄 사전 체크 API 및 기존 API 연동 구현 (완료일: 2026-11-13, GitHub Issue #5)
  - 핵심 결과: `DrugController` 검색 엔드포인트(`GET /api/v1/drugs/search`)에 `etcOtc`(`ALL`/`ETC`/`OTC`), `includeCanceled` 필터를 추가하고, `MedicationDrugInfoResponse`에 `etcOtcName`을 추가(하위 호환 유지)함. `DrugService.findDurCacheMapByItemSeqs` 배치 조회 헬퍼를 공용화하여 `MedicationService`의 등록·목록·상세·수정 전체 경로에 활성 약물 간 DUR 교차 경고를 N+1 없이 연동함. 또한 `POST /api/v1/profiles/{profileId}/medications/dur-check`(`VIEWER` 이상, `itemSeqs` 1~20건·`includeActiveMedications` 기본 `true`)를 구현해 신규 약물 상호 충돌 + 기존 활성 약물 충돌 + 단일 DUR/알레르기 경고 + `consultationNotice`를 반환함.
  - 검증 범위: `DrugControllerTest`(5건), `MedicationControllerTest`(6건), `MedicationServiceTest`(11건) 확장 및 `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 전체 42개 테스트 클래스 175개 케이스 100% 통과(통과 175, 실패 0, 오류 0, 건너뜀 0) 확인 완료 (Phase 05 통합 E2E 회귀 및 실 OpenAPI 스모크 검증은 후속 `TASK-P05-QA-01`에서 진행).
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P05-DEV-02` `DrugCache`/`DrugDurCache` 하이브리드 동기화·검색 캐싱 및 DUR 교차 검증 엔진 고도화 (완료일: 2026-11-13, GitHub Issue #3)
  - 핵심 결과: `DrugDataSource`, `DurContraindicatedTarget`, `DrugDurCache`(`drug_dur_caches` JSONB) 및 `DrugCache` 허가 메타·`pnDocText`·`permitRawPayload`·`permitSyncedAt` 확장을 구현함. `DrugService.searchDrugs`에 허가 목록 중심 검색·취소 필터링·Redis 6시간 fail-open 캐시(`drug:search:...`)·로컬 `e약은요` 요약 병합을 적용하고, `getOrSyncDrugCacheByItemSeq`에 `Executors.newVirtualThreadPerTaskExecutor()` 기반 허가상세/`e약은요`/DUR 번들 병렬 동기화 및 부분 장애 격리를 구현함. `DrugSafetyWarningEvaluator`에 DUR 7규칙 + 알레르기 교차 검증 8종, 양방향 병용·효능중복 매칭 및 `"담당 의사 또는 약사"` 상담 권고 문구 정책을 반영함.
  - 검증 범위: `DomainEntityMappingTest`(`DrugDurCache` JSONB 라운드트립), `DrugSafetyWarningEvaluatorTest`, `DrugServiceTest`, `DrugMedicationScheduleIntakeIntegrationTest` 확장 검증 및 `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 전체 42개 테스트 클래스 166개 케이스 100% 통과(통과 166, 실패 0, 오류 0, 건너뜀 0) 확인 완료 (`DrugController` 필터·`dur-check` 엔드포인트는 후속 `TASK-P05-DEV-03`, 실 OpenAPI 라이브 검증은 `TASK-P05-QA-01`에서 진행).
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P05-DEV-01` `Profile.pregnantOrNursing` 확장 및 식약처 제품 허가정보·DUR OpenAPI 클라이언트/XML 파서 구현 (완료일: 2026-11-13, GitHub Issue #1)
  - 핵심 결과: `Profile` 엔티티·DTO(`ProfileCreateRequest`, `ProfileUpdateRequest`, `ProfileDetailResponse`, `ProfileSummaryResponse`)·`ProfileService`에 `pregnantOrNursing`(기본 `false`)을 하위 호환 확장하고, `application.yaml` / `.env.example` / `SecurityConfig`에 `mfds.permit.*`, `mfds.dur.*` 설정을 등록함. `MfdsResponseSupport`(다형성 `body.items` JSON 파서 및 키 정규화 공용화), `MfdsXmlDocParser`(XXE 차단 DOM 파서 및 `NB_DOC_DATA` 경고·상호작용·이상반응 섹션 분리), `MfdsPermitClient`(3종), `MfdsDurClient`(9종)를 구현함.
  - 검증 범위: `MfdsResponseSupportTest`, `MfdsXmlDocParserTest`, `MfdsPermitClientTest`, `MfdsDurClientTest` 10개 신규 테스트 및 `ProfileServiceTest`/`ProfileControllerTest` 보강 포함 전체 42개 테스트 클래스 161개 케이스 100% 통과(통과 161, 실패 0, 오류 0, 건너뜀 0) 및 `.\gradlew.bat test check --no-daemon` 성공 확인 완료 (실 API 라이브 응답 확인은 실제 서비스키 환경에서 후속 진행).
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
- [Phase 03 완료 보관 기록 (TASKS_PHASE_03.md)](archive/TASKS_PHASE_03.md)
- [Phase 04 완료 보관 기록 (TASKS_PHASE_04.md)](archive/TASKS_PHASE_04.md)
- [Phase 05 완료 보관 기록 (TASKS_PHASE_05.md)](archive/TASKS_PHASE_05.md)
