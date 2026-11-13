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

### [DEV]

- [ ] `TASK-P05-DEV-02` `DrugCache`/`DrugDurCache` 하이브리드 동기화·검색 캐싱 및 DUR 교차 검증 엔진 고도화
  - 우선순위: P0 | Phase: 05 | 담당: DEV | 선행 조건: `TASK-P05-DEV-01`
  - 목표: `SRS.md` 4.4, 4.8, 5.6절에 따라 `DrugCache` 확장 및 `DrugDurCache`를 구현하고, 허가목록 중심 통합 검색(Redis 단기 캐시 적용) 및 Java 25 Virtual Threads 병렬 상세/DUR 동기화와 7대 안전 경고(의사·약사 상담 문구 포함) 평가기를 구현한다.
  - 상세 구현 지침:
    - `DrugCache` 확장(`etcOtcName`, `chart`, `mainIngredient`, `cancelName`, `dataSource`, `pnDocText`, `permitRawPayload`, `permitSyncedAt`) 및 `DrugDurCache` (`drug_dur_caches`, `contraindicatedItems` JSONB `@JdbcTypeCode(SqlTypes.JSON)` H2/PostgreSQL 양용) 구현.
    - `DrugService.searchDrugs`: 기존 DB 부분 캐시로 인한 검색 누락 버그를 제거하고 `getDrugPrdtPrmsnInq08` 중심 검색 + 허가취소(`CANCEL_NAME`) 기본 제외 + Redis 검색 결과 캐시(TTL 6h) + 로컬 `e약은요` 요약/이미지 결합 적용.
    - `DrugService.getOrSyncDrugCacheByItemSeq`: Virtual Threads로 허가상세(`DtlInq08`) + 이미지 누락 시 허가목록(`Inq08` `BIG_PRDT_IMG_URL`) + `e약은요` + DUR 8종을 병렬 동기화하며 한쪽 API 장애/미존재 시 부분 폴백 보장.
    - `DrugSafetyWarningEvaluator`: 7대 경고(`AGE_CAUTION`, `PREGNANCY_CONTRAINDICATION`, `CONCOMITANT_CONTRAINDICATION`, `EFFICACY_DUPLICATION`, `SPLIT_CAUTION`, `DOSAGE_LIMIT`, `DURATION_LIMIT`, `ALLERGY_CONTRAINDICATION`), `severity`/`source`/충돌 약물 필드, 및 모든 경고 메시지 내 담당 의사·약사 상담 권고 문구 포함.
  - 완료 기준 (DoD):
    - `DrugServiceTest`, `DrugSafetyWarningEvaluatorTest` 확장 작성(기존 테스트 호환 포함) 및 전체 테스트 통과

- [ ] `TASK-P05-DEV-03` 검색 필터 확장, `POST .../medications/dur-check` 일괄 사전 체크 API 및 기존 API 연동 구현
  - 우선순위: P1 | Phase: 05 | 담당: DEV | 선행 조건: `TASK-P05-DEV-02`
  - 목표: `API_SPEC.md` v1.1.0의 6.1~6.2절 및 7.1~7.3절 계약대로 `DrugController`, `MedicationController`, `MedicationService`를 확장·구현한다.
  - 상세 구현 지침:
    - `DrugController`: `GET /api/v1/drugs/search`에 `etcOtc`(`ALL`/`ETC`/`OTC`), `includeCanceled`(`false`) 쿼리 파라미터 추가 및 `DrugSearchItemResponse`/`DrugDetailResponse` 확장 필드(`etcOtcName`, `mainIngredient`, `chart`, `cancelName`, `pnDocText`, `durSummary`, `consultationNotice`, `dataSource`) 매핑.
    - `MedicationService` & `MedicationController`: `POST/GET /api/v1/profiles/{profileId}/medications` 응답의 `warnings`에 프로필 내 다른 활성 약물과의 병용금기·효능군중복 교차 검증 반영.
    - `POST /api/v1/profiles/{profileId}/medications/dur-check` (`VIEWER` 이상 권한, `itemSeqs` 1~20건 검증, `includeActiveMedications` 기본 `true`) 구현 — 신규 약물 간 상호 충돌 + 기존 활성 약물 충돌 + `consultationNotice` 반환.
  - 완료 기준 (DoD):
    - `DrugControllerTest`, `MedicationControllerTest`, `MedicationServiceTest` 확장 테스트 작성 및 전체 Gradle 빌드/테스트 통과

### [QA / DevOps]

- [ ] `TASK-P05-QA-01` 다중 식약처 OpenAPI 통합 검색·DUR 교차검증·임부금기·사전체크 E2E 회귀 검증
  - 우선순위: P0 | Phase: 05 | 담당: QA_DEVOPS | 선행 조건: `TASK-P05-DEV-03`
  - 목표: 전문의약품(허가정보 전용) 검색/상세 동기화, 일반의약품(`e약은요`+허가정보 하이브리드), `pregnantOrNursing=true` 임부금기 `DANGER` 판정, 활성 약물 간 병용금기/효능군중복, 다건 `dur-check` API 및 의사·약사 상담 문구 노출을 통합 테스트로 검증한다.
  - 완료 기준 (DoD):
    - 신규 통합 QA 테스트 추가 및 `.\gradlew.bat clean test check --no-daemon` 100% 통과(실패·건너뜀 0건)
    - 가능 시 로컬 Docker + 실제 API Key 기반 스모크 테스트로 `items` 응답 구조 실측 결과 기록

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P05-DEV-01` `Profile.pregnantOrNursing` 확장 및 식약처 제품 허가정보·DUR OpenAPI 클라이언트/XML 파서 구현 (완료일: 2026-11-13, GitHub Issue #1)
  - 핵심 결과: `Profile` 엔티티·DTO(`ProfileCreateRequest`, `ProfileUpdateRequest`, `ProfileDetailResponse`, `ProfileSummaryResponse`)·`ProfileService`에 `pregnantOrNursing`(기본 `false`)을 하위 호환 확장하고, `application.yaml` / `.env.example` / `SecurityConfig`에 `mfds.permit.*`, `mfds.dur.*` 설정을 등록함. `MfdsResponseSupport`(다형성 `body.items` JSON 파서 및 키 정규화 공용화), `MfdsXmlDocParser`(XXE 차단 DOM 파서 및 `NB_DOC_DATA` 경고·상호작용·이상반응 섹션 분리), `MfdsPermitClient`(3종), `MfdsDurClient`(9종)를 구현함.
  - 검증 범위: `MfdsResponseSupportTest`, `MfdsXmlDocParserTest`, `MfdsPermitClientTest`, `MfdsDurClientTest` 10개 신규 테스트 및 `ProfileServiceTest`/`ProfileControllerTest` 보강 포함 전체 42개 테스트 클래스 161개 케이스 100% 통과(통과 161, 실패 0, 오류 0, 건너뜀 0) 및 `.\gradlew.bat test check --no-daemon` 성공 확인 완료 (실 API 라이브 응답 확인은 실제 서비스키 환경에서 후속 진행).
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P05-PM-01` 다중 식약처 OpenAPI(제품 허가정보·DUR 품목정보) 연동 기획, `SRS`/`API_SPEC` 개정 및 Phase 05 WBS 등록 (완료일: 2026-11-13)
  - 핵심 결과: 공공데이터포털 OpenAPI 2종(`DrugPrdtPrmsnInfoService08` 3종, `DURPrdlstInfoService03` 9종) Swagger 명세를 조사하고, `Profile.pregnantOrNursing` 추가·`DrugCache` 하이브리드 확장·`DrugDurCache` 신설·허가정보 중심 통합 검색·다건 사전 체크 `POST .../medications/dur-check` 및 의사/약사 상담 권고 문구를 반영해 `SRS.md` v1.1.0, `API_SPEC.md` v1.1.0, Phase 05 Backlog(`DEV-01~03`, `QA-01`, `PM-02`) 및 `front/.md/docs/*` 동기화를 완료함.
  - 검증 범위: Swagger 오퍼레이션/파라미터 대조, 문서 링크·UTF-8·CJK 무결성, `TASKS.md` 5개 요약 제한 및 `PM.md` 소스 미수정 원칙 검증 완료 (구현 및 라이브 API 응답 확인은 후속 `TASK-P05-DEV-01~03`에서 진행).
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P04-PM-01` 전체 Phase(01~04) 완료 산출물 종합 검수 및 `FEATURES.md` 릴리스 반영 (완료일: 2026-11-13)
  - 핵심 결과: Phase 01~04 전체 20개 일감의 아카이브 원문(`TASKS_PHASE_01.md`~`04.md`) 누락 여부, `Recent Completions` 5개 제한 준수, `FEATURES.md` 내 15개 기능 그룹·43개 Java 파일·36개 API 엔드포인트 정합성 및 `README.md` 로드맵 최신화를 완료함.
  - 검증 범위: 전체 20개 Task ID 아카이브 존재, `FEATURES.md` 파일/링크 유효성, UTF-8 인코딩 자동 검증 완료 (제품 코드 및 테스트는 선행 `TASK-P04-QA-01`에서 151건 전원 통과 검증 완료).
  - 원문 링크: [TASKS_PHASE_04.md](archive/TASKS_PHASE_04.md)

- [x] `TASK-P04-QA-01` 미복용(`MISSED`) 자동 전환·Snooze 스케줄러 및 전체 사용자 플로우 E2E 회귀 검증 (완료일: 2026-11-13)
  - 핵심 결과: `@SpringBootTest` + Virtual Threads + H2(PostgreSQL 모드) 기반 통합 QA 테스트(`NotificationSchedulerStatisticsIntegrationTest`)를 작성하여 Web Push 구독 Upsert/해제 및 `GONE` 만료 구독 자동 비활성화, 자정 선생성·정시/Snooze 알림, 유예 시간(`missedThresholdMinutes`) 경과 시 `MISSED` 자동 전환 및 `receiveMissedAlert=true` 보호자 케어 알림 필터링, 월간 캘린더·순응도 통계 정합성 및 RBAC 차단을 검증함.
  - 검증 범위: `.\gradlew.bat test check --no-daemon --rerun-tasks` 성공 및 신규 통합 테스트 3건 포함 전체 38개 테스트 클래스 151개 케이스 100% 통과(통과 151, 실패 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_04.md](archive/TASKS_PHASE_04.md)

- [x] `TASK-P04-DEV-03` 프로필별 월간 복약 캘린더 및 복약 순응도(Adherence Rate) 통계 리포트 API 구현 (완료일: 2026-11-13)
  - 핵심 결과: `IntakeStatisticsService`, `IntakeStatisticsController` 및 `IntakeLogController` 캘린더 엔드포인트를 구현하여 월간 캘린더 일자별 달성 배지(`ALL_TAKEN`, `PARTIAL`, `HAS_MISSED`, `NONE`)·달성률 요약(`GET .../intake-logs/calendar`) 및 기간별 전체·약물별 복약 순응도 통계(`GET .../statistics/adherence`)를 제공함.
  - 검증 범위: `IntakeStatisticsServiceTest`, `IntakeStatisticsControllerTest`, `IntakeLogControllerTest` 6개 테스트 케이스 신규 추가, 전체 37개 테스트 클래스 148개 케이스 100% 통과(통과 148, 실패 0, 오류 0, 건너뜀 0) 및 `./gradlew test check --no-daemon` 성공 확인 완료.
  - 원문 링크: [TASKS_PHASE_04.md](archive/TASKS_PHASE_04.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
- [Phase 03 완료 보관 기록 (TASKS_PHASE_03.md)](archive/TASKS_PHASE_03.md)
- [Phase 04 완료 보관 기록 (TASKS_PHASE_04.md)](archive/TASKS_PHASE_04.md)
- [Phase 05 완료 보관 기록 (TASKS_PHASE_05.md)](archive/TASKS_PHASE_05.md)
