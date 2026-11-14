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

- [ ] `TASK-P06-DEV-01` 약물 그룹화(`Medication.groupName`) 모델·CRUD·필터·고유 목록 및 스케줄/체크리스트/통계 응답 전파 구현
  - 우선순위: P1 | Phase: 06 | 담당: DEV | 선행 조건: `TASK-P06-PM-01` (완료)
  - 목표: [SRS.md](../docs/SRS.md) 4.5·5.8절 및 [API_SPEC.md](../docs/API_SPEC.md) 7.1~7.4·8.1~8.2·9.1·9.5절 명세에 따라 `Medication.groupName`(`VARCHAR(50)`, `nullable`, 인덱스 `idx_medications_profile_active_group`)을 추가하고, 등록/수정(생략·`null` 시 유지 vs `""`·공백 전달 시 `null` 해제)·목록 필터(`?groupName=` — 비공백 `.trim()` 일치 및 `""` 미분류 필터; DUR 교차 경고는 필터 무관 전체 활성 약물 기준 유지)·고유 그룹 목록(`GET .../medications/groups`) 및 `IntakeScheduleResponse.medicationGroupName`·`IntakeLogItemResponse.medicationGroupName`·`MedicationAdherenceResponse.groupName` 전파를 구현한다.
  - 완료 기준 (DoD):
    - 기존 데이터 보유 PostgreSQL `ddl-auto: update` 무오류 호환 및 기존 `JOIN FETCH` 쿼리 N+1 미발생 확인
    - `MedicationServiceTest`, `MedicationControllerTest`, `IntakeScheduleServiceTest`, `IntakeLogServiceTest`, `IntakeStatisticsServiceTest`, `DomainEntityMappingTest` 보강 및 `.\gradlew.bat test check --no-daemon` 100% 통과

- [ ] `TASK-P06-DEV-02` 약물 그룹명 반영 Web Push 문구 개선 및 동시간대 그룹 단위 묶음(Bundled) 알림 발송 구현
  - 우선순위: P1 | Phase: 06 | 담당: DEV | 선행 조건: `TASK-P06-DEV-01`
  - 목표: [SRS.md](../docs/SRS.md) 5.8절 및 [API_SPEC.md](../docs/API_SPEC.md) 10.3절 명세에 따라 `IntakeNotificationBatchService`의 정시(`INTAKE_REMINDER`), 다시 알림(`INTAKE_SNOOZE_REMINDER`), 보호자 미복용(`CAREGIVER_MISSED_ALERT`) 3종 알림 발송 시 `Medication.groupName` 기반 문구(`"[그룹명 · 약품명]"`) 및 동시간대 프로필+그룹 단위 묶음 발송(`"[그룹명 · 대표약품명 외 N건]"`, 미분류 `groupName == null`은 개별 단건 발송)을 구현한다(`instructionsMemo` 미포함).
  - 완료 기준 (DoD):
    - 묶음 발송 시에도 묶음 내 모든 `IntakeLog`의 `reminderSent`/`snoozeReminderSent`/`MISSED` 상태 일괄 갱신 보장
    - `public/sw.js` 하위 호환 대표 `data.intakeLogId`(`snoozeCount` 포함) 유지 및 확장 필드(`intakeLogIds`, `count`, `groupName`) 전달
    - `IntakeNotificationBatchServiceTest` 단건/그룹묶음/미분류개별/3종알림 케이스 보강 및 `.\gradlew.bat test check --no-daemon` 100% 통과

- [ ] `TASK-P06-DEV-03` 복수 시간대·다건 스케줄 원자적 일괄 등록 API(`POST /api/v1/profiles/{profileId}/schedules/batch`) 구현
  - 우선순위: P2 | Phase: 06 | 담당: DEV | 선행 조건: `TASK-P06-PM-01` (완료)
  - 목표: [API_SPEC.md](../docs/API_SPEC.md) 8.3절 명세에 따라 `IntakeScheduleController`·`IntakeScheduleService`에 `IntakeScheduleBatchCreateRequest`(`schedules`: 1~30건) 및 `IntakeScheduleBatchCreateResponse`를 구현하여 단일 `@Transactional` 경계에서 검증·생성하고 당일 `IntakeLog`를 일괄 보정한다(기존 단건 `POST .../schedules` 계약 유지).
  - 완료 기준 (DoD):
    - 요청 내 1건이라도 실패(`MEDICATION_NOT_FOUND`, `SCHEDULE_INVALID_CONFIG`) 시 전체 롤백 및 `EDITOR` 이상 권한 검증 완료
    - `IntakeScheduleControllerTest`, `IntakeScheduleServiceTest` 보강 및 `.\gradlew.bat test check --no-daemon` 100% 통과

### [QA / DevOps]

- [ ] `TASK-P06-QA-01` Phase 06 약물 그룹화·묶음 Web Push·일괄 스케줄 등록 E2E 회귀 및 DB 호환 검증
  - 우선순위: P1 | Phase: 06 | 담당: QA_DEVOPS | 선행 조건: `TASK-P06-DEV-01`, `TASK-P06-DEV-02`, `TASK-P06-DEV-03`
  - 목표: 약물 `groupName` CRUD·빈 문자열 해제·`?groupName=` 필터·`/medications/groups`·스케줄/체크리스트/통계 응답 전파, 3종 알림 그룹/묶음 Web Push 페이로드 및 로그 플래그 정합성, `/schedules/batch` 1건 오류 시 전체 롤백·RBAC, 기존 데이터 잔존 로컬 PostgreSQL `ddl-auto: update` 무오류 기동을 통합 E2E 검증한다.
  - 완료 기준 (DoD):
    - 신규 통합 테스트 포함 `.\gradlew.bat clean test check --no-daemon` 100% 통과(실패·건너뜀 0건)
    - 기존 데이터 보유 로컬 PostgreSQL `bootRun` 기동 시 `group_name`·`idx_medications_profile_active_group` 무손실 반영 확인 및 결과 기록

### [PM]

- [ ] `TASK-P06-PM-02` Phase 06 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 `BACKEND_RECOMMENDATIONS.md` 최종 동기화
  - 우선순위: P1 | Phase: 06 | 담당: PM | 선행 조건: `TASK-P06-QA-01`
  - 목표: `TASK-P06-DEV-01~03` 및 `TASK-P06-QA-01` 완료 산출물 검수 후 39개 API 명세 실제 구현 일치 점검, `FEATURES.md`·`README.md` 릴리스 반영, `front/.md/docs/*` 최종 구현 완료 상태 갱신 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) `완료(Resolved)` 전환을 완료한다.
  - 완료 기준 (DoD):
    - `TASKS_PHASE_06.md` 원문 보관 누락 없음 및 `Recent Completions` 5개 제한 준수 확인
    - `FEATURES.md`·`README.md` 및 `front/.md/docs/*` 4종(실존 파일·링크·UTF-8·CJK) 최종 무결성 검증 완료

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P06-PM-01` Phase 06 약물 그룹화·묶음 Web Push·일괄 스케줄 등록 기획, `SRS`/`API_SPEC` 개정, WBS 등록 및 프론트 문서 동기화 (완료일: 2026-11-14)
  - 핵심 결과: 프론트엔드 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md)를 검토·수용하여 `Medication.groupName`(최대 50자, 빈 문자열 해제, `?groupName=` 필터, `GET .../medications/groups`, 스케줄·체크리스트·통계 DTO 전파), 3종 Web Push `"[그룹명 · 약품명]"` 표기 및 동시간대 프로필+그룹 단위 묶음 발송(`sw.js` 대표 `intakeLogId` 호환), `POST .../schedules/batch`(1~30건 단일 트랜잭션, `P2`) 계약을 `SRS.md` v1.2.0 및 `API_SPEC.md` v1.2.0(39개 엔드포인트)에 확정 반영함. 또한 Phase 06 WBS(`DEV-01~03`, `QA-01`, `PM-02`)를 등록하고 `front/.md/docs/*` 4종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`, `BACKEND_RECOMMENDATIONS.md`)을 Phase 01~05 완료/Phase 06 구현 대기 구분과 함께 동기화함.
  - 검증 범위: 수정·신규 문서 8종 UTF-8 인코딩 및 CJK·치환문자(`U+FFFD`) 0건, 양방향 `API_SPEC.md` 일치·39개 엔드포인트 행·링크 실존 검증, `TASKS.md` `Recent Completions` 5개 제한 준수, `git status` 기준 제품 소스 코드 미수정 확인 완료.
  - 원문 링크: [TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)

- [x] `TASK-P05-PM-02` Phase 05 다중 식약처 API · DUR 고도화 완료 검수 및 `FEATURES.md` 릴리스 반영 (완료일: 2026-11-13)
  - 핵심 결과: `TASK-P05-QA-01` 실응답·E2E 통과 결과 검수 후 37개 API 명세 및 실제 구현 세부 계약(`drugCacheId: null`, `@JsonInclude(NON_NULL)`, `dur-check` `consultationNotice` 2종 분기·`conflicts` 구조 등)을 `back/.md/docs/API_SPEC.md`·`front/.md/docs/*` 3종에 최종 동기화하고, `FEATURES.md` 기능 카탈로그/파일 링크 52종 및 `README.md` Phase 05 `(완료)` 로드맵을 릴리스 반영함.
  - 검증 범위: 수정 문서 9종 UTF-8·CJK 오염 0건, 양방향 `API_SPEC.md` 본문 일치(`Compare-Object`)·37개 엔드포인트 행·`FEATURES.md` Java 파일 52종 및 `archive/TASKS_PHASE_01~05.md` 실존 검증(`MISSING 0건`), `TASKS.md` `Recent Completions` 5개 제한 준수, `git status` 소스 코드 미수정 확인 완료.
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P05-QA-01` 다중 식약처 OpenAPI 통합 검색·DUR 교차검증·임부금기·사전체크 E2E 회귀 검증 (완료일: 2026-11-13)
  - 핵심 결과: `Phase05MultiApiDurSafetyIntegrationTest` 3개 시나리오 작성 및 `TASK-P05-DEV-04`·`TASK-P05-DEV-05` 수정 병합 후 `.\gradlew.bat clean test check --no-daemon` 전체 **43개 테스트 클래스 / 182개 케이스 100% 통과**(실패·오류·건너뜀 0건) 확인함.
  - 검증 범위: 기존 데이터 잔존 기본 로컬 `phillog` DB(`profiles` 41행, `drug_caches` 15행) 대상 `bootRun` 기동 시 DDL 경고·오류 0건 및 `.env` 실 공공데이터 OpenAPI 키 기반 검색/Redis 캐시(`9ms`)·상세 동기화(`PERMIT_INFO`/`EASY_DRUG`/`HYBRID`)·임부금기(`DANGER`)·`dur-check` 교차검증·미존재 `999999999` DUR 무오염(`404`)·비표준 JSON `502` 차단 회귀 E2E 검증 완료함.
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P05-DEV-05` 식약처 OpenAPI 비표준 게이트웨이 JSON 응답의 빈 결과(`404 DRUG_NOT_FOUND`) 오분류 방지 방어 강화 (완료일: 2026-11-13, GitHub Issue #8)
  - 핵심 결과: `MfdsResponseSupport.isNoDataOrValidateEnvelope` 공용 검증 헬퍼를 도입해 `resultCode="03"`만 정상 빈 결과로 허용하고 `header`·`body` 동시 누락, `resultCode` 누락, `body` 누락 등 비표준 JSON 응답을 `502 DRUG_EXTERNAL_API_ERROR`로 격리함. `MfdsEasyDrugClient.validateApiResponse`의 중복 검증을 해당 공용 헬퍼로 통합했으며, `DrugService.getOrSyncDrugCacheByItemSeq`가 외부 API 실패/미존재 시 `upsertDurCache`를 먼저 실행하지 않도록 순서를 정비해 불필요한 시퀀스 소비·롤백을 차단함.
  - 검증 범위: `MfdsResponseSupportTest`, `MfdsEasyDrugClientTest`, `DrugServiceTest` 비표준 JSON 및 DUR 미저장 검증 케이스 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 42개 테스트 클래스 179개 케이스 100% 통과(통과 179, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

- [x] `TASK-P05-DEV-04` 기존 데이터 보유 PostgreSQL DB(`phillog`) `NOT NULL` 컬럼 `ddl-auto: update` 누락 HTTP 500 결함 수정 (완료일: 2026-11-13, GitHub Issue #7)
  - 핵심 결과: `Profile.pregnantOrNursing`(`@ColumnDefault("false")`) 및 `DrugCache.dataSource`(`@ColumnDefault("'EASY_DRUG'")`)에 DB `DEFAULT` 제약을 추가해 기존 행이 존재하는 PostgreSQL DB에서도 Hibernate `ddl-auto: update`가 `ALTER TABLE ... ADD COLUMN ... DEFAULT ... NOT NULL`을 경고 없이 무중단 적용하도록 수정함.
  - 검증 범위: 수정 전 `phillog` 복제본(`phillog_repro`)에서 DDL 오류 및 `POST /api/v1/auth/signup` 500 재현 후, 수정본으로 복제 DB 및 실제 Docker `phillog`(`profiles` 40행·`drug_caches` 9행 보존) 기동 시 DDL 경고 0건·기본값 백필·회원가입/프로필/의약품 API 정상 응답 및 `DomainEntityMappingTest` Native `INSERT` 테스트 포함 전체 42개 테스트 클래스 179개 케이스 100% 통과 확인 완료.
  - 원문 링크: [TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
- [Phase 03 완료 보관 기록 (TASKS_PHASE_03.md)](archive/TASKS_PHASE_03.md)
- [Phase 04 완료 보관 기록 (TASKS_PHASE_04.md)](archive/TASKS_PHASE_04.md)
- [Phase 05 완료 보관 기록 (TASKS_PHASE_05.md)](archive/TASKS_PHASE_05.md)
- [Phase 06 완료 보관 기록 (TASKS_PHASE_06.md)](archive/TASKS_PHASE_06.md)
