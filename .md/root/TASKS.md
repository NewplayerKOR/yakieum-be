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

(현재 대기 중인 QA / DevOps 작업 없음)

### [PM]

(현재 대기 중인 PM 작업 없음)

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P06-PM-02` Phase 06 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 `BACKEND_RECOMMENDATIONS.md` 최종 동기화 (완료일: 2026-11-14)
  - 핵심 결과: Phase 06 구현(`DEV-01~03`)·QA(`QA-01`, `44개 클래스 / 200개 케이스` 통과) 산출물과 `SRS.md`·`API_SPEC.md`(v1.2.0, 39개 엔드포인트) 일치 검수(그룹 필터 시 `activePeersPool` 비필터 유지, `WebPushPayload.data`의 `intakeLogIds`·`count`·`groupName` 상시 포함 및 스누즈 태그 `intake-snooze-group-{repId}-{maxSnoozeCount}` 정밀 반영)를 마치고 `예정`/`대기` 임시 문구를 제거함. `FEATURES.md` 기능 카탈로그·`2026-11-14` 로그 및 `README.md` Roadmap을 최신화하고, `front/.md/docs/*` 4종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`, `BACKEND_RECOMMENDATIONS.md` `완료(Resolved)`)을 최종 구현 완료 상태로 동기화함.
  - 검증 범위: 백엔드·프론트엔드 관련 문서 10종 UTF-8 인코딩·CJK/치환문자 0건·링크 실존 검증, 양방향 `API_SPEC.md` 39개 엔드포인트·참조 치환 3줄 외 완전 일치, `FEATURES.md` Java 소스 파일 실존, `TASKS_PHASE_06.md` 6건 보관 및 `Recent Completions` 5건 유지, 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)

- [x] `TASK-P06-QA-01` Phase 06 약물 그룹화·묶음 Web Push·일괄 스케줄 등록 E2E 회귀 및 DB 호환 검증 (완료일: 2026-11-14)
  - 핵심 결과: `Phase06GroupBundleBatchIntegrationTest` 3개 통합 시나리오를 신설하여 `.\gradlew.bat clean test check --no-daemon` 전체 **44개 테스트 클래스 / 200개 케이스 100% 통과**(실패·오류·건너뜀 0건)를 확인함.
  - 검증 범위: Phase 05 복제 PostgreSQL(`phillog_qa_p06`, `medications` 33건) `ddl-auto=update` 무손실 마이그레이션 기동(3.498초)·라이브 HTTP E2E 스모크 및 기본 로컬 `phillog` DB(`medications` 33건 유지) `bootRun` 무오류 기동(3.589초, `/api/health` 200) 검증 완료함.
  - 원문 링크: [TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)

- [x] `TASK-P06-DEV-03` 복수 시간대·다건 스케줄 원자적 일괄 등록 API(`POST /api/v1/profiles/{profileId}/schedules/batch`) 구현 (완료일: 2026-11-14, GitHub Issue #12)
  - 핵심 결과: `IntakeScheduleBatchCreateRequest`(1~30건 검증)·`IntakeScheduleBatchCreateResponse`를 신설하고, `IntakeScheduleService` 공용 헬퍼(`findProfileMedicationOrThrow`, `prepareScheduleEntity`, `buildPendingIntakeLog`) 기반 단일 `@Transactional` `createSchedulesBatch` 및 `IntakeScheduleController` `@PostMapping("/batch")` 엔드포인트를 구현함. 전 항목 선행 검증 후 `saveAll`·당일 `IntakeLog` 일괄 보정을 수행해 1건 실패 시 부분 저장 없이 전체 롤백을 보장함.
  - 검증 범위: `IntakeScheduleServiceTest` 3건·`IntakeScheduleControllerTest` 3건·`DrugMedicationScheduleIntakeIntegrationTest` 1건(`VIEWER` 403·원자적 롤백·2건 일괄 생성) 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 43개 테스트 클래스 197개 케이스 100% 통과(통과 197, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)

- [x] `TASK-P06-DEV-02` 약물 그룹명 반영 Web Push 문구 개선 및 동시간대 그룹 단위 묶음(Bundled) 알림 발송 구현 (완료일: 2026-11-14, GitHub Issue #11)
  - 핵심 결과: `IntakeNotificationBatchService`에 `partitionLogsByGroup`·`buildNotificationPayload`·`buildMedicationLabel` 공용 헬퍼를 도입하여 정시(`INTAKE_REMINDER`)·보호자 미복용(`CAREGIVER_MISSED_ALERT`)은 `(profileId, scheduledDateTime.toInstant(), groupName)`, 다시 알림(`INTAKE_SNOOZE_REMINDER`)은 `(profileId, groupName)` 기준으로 동시간대·그룹 단위 묶음 발송(`"[그룹명 · 대표약품명 외 N-1건]"`, 단건 `"[그룹명 · 약품명]"`, 미분류 개별 `"[약품명]"`, `instructionsMemo` 제외)을 구현하고 묶음 내 전체 `IntakeLog` 상태 플래그 일괄 갱신 및 `sw.js` 호환 `WebPushPayload.data`(`intakeLogId`, `intakeLogIds`, `count`, `groupName`, 최대 `snoozeCount`)를 적용함.
  - 검증 범위: `IntakeNotificationBatchServiceTest` 3종 시나리오 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 43개 테스트 클래스 190개 케이스 100% 통과(통과 190, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)

- [x] `TASK-P06-DEV-01` 약물 그룹화(`Medication.groupName`) 모델·CRUD·필터·고유 목록 및 스케줄/체크리스트/통계 응답 전파 구현 (완료일: 2026-11-14, GitHub Issue #10)
  - 핵심 결과: `Medication.groupName`(`VARCHAR(50)`, `nullable`, 인덱스 `idx_medications_profile_active_group`)·`patchGroupName`·고유 그룹 목록 쿼리를 추가하고, 등록/수정/목록 필터(`?groupName=` 비공백 `.trim()` 및 `""` 미분류 필터; DUR 교차 경고 전체 활성 풀 `activePeersPool` 유지)·`GET .../medications/groups?activeOnly=`·하위 DTO(`IntakeScheduleResponse.medicationGroupName`, `IntakeLogItemResponse.medicationGroupName`, `MedicationAdherenceResponse.groupName`) 전파를 완료함.
  - 검증 범위: 9개 테스트 파일 보강 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 43개 테스트 클래스 187개 케이스 100% 통과(실패·오류·건너뜀 0건), 복제 PostgreSQL(`phillog_p06_verify`, `medications` 33건) `ddl-auto=update` 기동(3.955초)·데이터 무손실·인덱스 생성 검증 완료.
  - 원문 링크: [TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
- [Phase 03 완료 보관 기록 (TASKS_PHASE_03.md)](archive/TASKS_PHASE_03.md)
- [Phase 04 완료 보관 기록 (TASKS_PHASE_04.md)](archive/TASKS_PHASE_04.md)
- [Phase 05 완료 보관 기록 (TASKS_PHASE_05.md)](archive/TASKS_PHASE_05.md)
- [Phase 06 완료 보관 기록 (TASKS_PHASE_06.md)](archive/TASKS_PHASE_06.md)
