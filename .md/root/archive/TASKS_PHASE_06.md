# TASKS_PHASE_06.md - Phase 06 완료 보관 기록

본 문서는 `TASKS.md`의 Phase 06 완료 작업 원문과 검증 근거를 보관한다.

---

- [x] `TASK-P06-PM-01` Phase 06 약물 그룹화·묶음 Web Push·일괄 스케줄 등록 기획, `SRS`/`API_SPEC` 개정, WBS 등록 및 프론트 문서 동기화
  - 우선순위: P1
  - Phase: 06
  - 담당: PM
  - 선행 조건: `TASK-P05-PM-02`
  - 완료일: 2026-11-14
  - 목표: 프론트엔드 팀 논의 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md)를 바탕으로 Phase 06 백엔드 확정 설계(약물 `groupName` 모델링, Web Push `groupName` 표기·동시간대 그룹 묶음 알림, 복수 시간대 `/schedules/batch` 일괄 등록)를 도메인·API 명세에 반영하고 Phase 06 WBS 일감을 `TASKS.md`에 할당하며 프론트엔드 전달 문서를 동기화한다.
  - 확인 및 확정 결과:
    - **약물 그룹 모델 확정 (`Option A`: `Medication.groupName`)**:
      - `medications.group_name` (`VARCHAR(50)`, `nullable`, 기본값 `NULL`, 인덱스 `idx_medications_profile_active_group`) 추가 및 `POST`/`PATCH` 공백 제거(`.trim()`) 규칙·`PATCH` 빈 문자열(`""`/공백) 전달 시 `null` 그룹 해제(`null`/키 생략 시 기존 값 유지) 규격을 [SRS.md](file:///C:/dev/work/phil-log/back/.md/docs/SRS.md) 4.5·5.8절에 명문화함.
      - `GET /api/v1/profiles/{profileId}/medications`에 `groupName` 선택 필터(비어있지 않으면 `.trim()` 일치 필터, `""`이면 미분류 `groupName == null` 필터; DUR 교차 경고는 필터 무관 프로필 전체 활성 약물 기준 유지)를 추가하고, 고유 그룹명 목록 엔드포인트 `GET /api/v1/profiles/{profileId}/medications/groups` 신설 및 `MedicationResponse`(`groupName`), `IntakeScheduleResponse`(`medicationGroupName`), `IntakeLogItemResponse`(`medicationGroupName`), `MedicationAdherenceResponse`(`groupName`) 응답 전파를 [API_SPEC.md](file:///C:/dev/work/phil-log/back/.md/docs/API_SPEC.md) v1.2.0에 명세화함.
    - **Web Push 문구 개선 및 동시간대 묶음 알림 확정 (`Option A`: 프로필 + 그룹 단위 묶음)**:
      - 정시(`INTAKE_REMINDER`), 다시 알림(`INTAKE_SNOOZE_REMINDER`), 보호자 미복용(`CAREGIVER_MISSED_ALERT`) 3종 모두에 `groupName` 표기를 적용하되 `instructionsMemo`는 잠금화면 푸시 본문에서 제외함.
      - 그룹 지정 단건(`"[<groupName> · <displayName>]"`)·다건 묶음(`"[<groupName> · <대표 displayName> 외 <count-1>건]"`, 묶음 단위 `INTAKE_REMINDER`/`CAREGIVER_MISSED_ALERT`: `(profileId, scheduledDateTime, groupName)`, `INTAKE_SNOOZE_REMINDER`: `(profileId, groupName)`) 및 `groupName == null` 미분류 약물의 개별 단건 발송 규칙을 확정함.
      - 묶음 내 전체 `IntakeLog` 발송/미복용 플래그(`reminderSent`, `snoozeReminderSent`, `MISSED`) 일괄 갱신 및 `public/sw.js` 하위 호환 대표 `data.intakeLogId`(`snoozeCount` 포함) 유지 + 확장 메타(`intakeLogIds`, `count`, `groupName`) 규격을 `SRS.md` 5.8절 및 `API_SPEC.md` 10.3절에 정의함.
    - **복수 시간대 스케줄 일괄 등록 포함 (`P2`)**:
      - `POST /api/v1/profiles/{profileId}/schedules/batch` (`schedules`: `1`~`30`건, 단일 `@Transactional` 전체 성공/롤백 및 당일 `IntakeLog` 일괄 보정, 기존 단건 `POST .../schedules` 유지) 규격을 `API_SPEC.md` 8.3절에 신설해 전체 엔드포인트를 37개 → 39개로 확장함.
    - **작업 분배 및 프론트엔드 문서 동기화**:
      - `TASKS.md` Backlog에 `TASK-P06-DEV-01` (`P1`), `TASK-P06-DEV-02` (`P1`), `TASK-P06-DEV-03` (`P2`), `TASK-P06-QA-01` (`P1`), `TASK-P06-PM-02` (`P1`) 5개 일감을 등록함.
      - `C:\dev\work\phil-log\front\.md\docs\` 내 `API_SPEC.md`(v1.2.0, 39개 행), `FRONTEND_HANDOFF.md`(v1.2.0), `PROJECT_OVERVIEW.md`(v1.2.0), `BACKEND_RECOMMENDATIONS.md`(계약 확정·구현 대기 상태 전환)를 모두 동기화하면서 Phase 01~05(37개 구현 완료)와 Phase 06(사전 계약·구현 대기)을 명확히 구분 표기함.
  - 검증 범위 및 결과:
    - 수정·신규 문서 8종(`SRS.md`, `back/.md/docs/API_SPEC.md`, `front/.md/docs/API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`, `BACKEND_RECOMMENDATIONS.md`, `TASKS.md`, `archive/TASKS_PHASE_06.md`) 대상 UTF-8 인코딩 및 CJK·치환문자(`U+FFFD`) `0건` 검증, `API_SPEC.md` 양방향 본문 비교(프론트용 `FRONTEND_HANDOFF.md` 참조 3행 외 완전 일치) 및 39개 엔드포인트 요약표 행 수 검증, 전체 상대/파일 링크 실존 검증, `TASKS.md` `Recent Completions` 5개 제한 준수 및 `PM.md` 소스 코드(`.java`/`.ts`) 미수정(`git status` 확인) 검증 완료.
  - 미실행/유의 사항:
    - 본 작업은 PM 사전 계약·기획 및 WBS 할당 작업이므로 Java 제품 코드 수정 및 Gradle 빌드·테스트는 수행하지 않았으며, 백엔드 구현·단위/통합 테스트·DB 호환 검증은 후속 `TASK-P06-DEV-01`~`03` 및 `TASK-P06-QA-01`에서 수행한다.

---

- [x] `TASK-P06-DEV-01` 약물 그룹화(`Medication.groupName`) 모델·CRUD·필터·고유 목록 및 스케줄/체크리스트/통계 응답 전파 구현
  - 우선순위: P1
  - Phase: 06
  - 담당: DEV
  - 선행 조건: `TASK-P06-PM-01`
  - 완료일: 2026-11-14
  - GitHub Issue: `#10` (`feat/phase06-dev-01-03` 브랜치)
  - 목표: 약물 엔티티에 선택적 그룹명(`groupName`)을 도입하고, 등록/수정/조회/필터링/고유 목록 조회 API와 스케줄·체크리스트·통계 응답까지 일관되게 전파한다.
  - 구현 결과:
    - **엔티티·리포지토리 (`Medication`, `MedicationRepository`)**: `medications.group_name`(`VARCHAR(50)`, nullable) 및 복합 인덱스 `idx_medications_profile_active_group(profile_id, active, group_name)` 추가, `patchGroupName(String)` 공백 정규화(`trim()` 후 빈 문자열이면 `null`) 구현, 활성/전체 고유 그룹명 `DISTINCT` 정렬 조회 쿼리(`findDistinctGroupNamesByProfileIdAndActiveTrue`, `findDistinctGroupNamesByProfileId`) 추가.
    - **DTO·서비스·컨트롤러 (`MedicationCreateRequest`, `MedicationUpdateRequest`, `MedicationResponse`, `MedicationService`, `MedicationController`)**: `@Size(max = 50)` 검증 및 등록/부분수정(`null` 미전달 시 유지, `""`/공백 전달 시 `null` 해제) 지원, `GET /api/v1/profiles/{profileId}/medications?groupName=` 필터링(공백/빈 문자열 `groupName=""`은 미지정 약물 필터, 미필터 활성 풀 `activePeersPool` 보존으로 DUR 교차 경고 누락 방지), `GET /api/v1/profiles/{profileId}/medications/groups?activeOnly=` 고유 그룹 목록 엔드포인트 구현.
    - **하위 도메인 응답 전파 (`IntakeScheduleResponse`, `IntakeLogItemResponse`, `MedicationAdherenceResponse`, `IntakeStatisticsService`)**: 스케줄 응답 `medicationGroupName`, 복약 기록 응답 `medicationGroupName`, 복약 순응도 통계 응답 `groupName` 전파 완료.
  - 검증 범위 및 결과:
    - 9개 테스트 파일(`DomainEntityMappingTest`, `MedicationServiceTest`, `MedicationControllerTest`, `IntakeScheduleServiceTest`, `IntakeScheduleControllerTest`, `IntakeLogServiceTest`, `IntakeLogControllerTest`, `IntakeStatisticsServiceTest`, `IntakeStatisticsControllerTest`) 보강 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 `BUILD SUCCESSFUL in 25s` (`CLASSES=43, TESTS=187, FAILURES=0, ERRORS=0, SKIPPED=0`).
    - 운영 스키마 기반 복제 PostgreSQL(`phillog_p06_verify`, `medications` 33건, `group_name` 삭제 상태) 대상 `bootJar` `ddl-auto=update` 부팅 검증 결과 3.955초 기동 성공(`BOOT_STARTED=True`), 기존 33건 데이터 손실 0건 및 `group_name character varying(50)`·`idx_medications_profile_active_group` 생성 확인.
  - 미실행/유의 사항:
    - 실환경 배포 DB에서 기존에 다른 스키마/데이터 변동이 있는 경우 최종 배포 직전 마이그레이션 점검 필요; 이후 묶음 Web Push(`TASK-P06-DEV-02`) 및 일괄 스케줄 등록(`TASK-P06-DEV-03`)이 동일 브랜치에서 순차 구현됨.

---

- [x] `TASK-P06-DEV-02` 약물 그룹명 반영 Web Push 문구 개선 및 동시간대 그룹 단위 묶음(Bundled) 알림 발송 구현
  - 우선순위: P1
  - Phase: 06
  - 담당: DEV
  - 선행 조건: `TASK-P06-DEV-01`
  - 완료일: 2026-11-14
  - GitHub Issue: `#11` (`feat/phase06-dev-01-03` 브랜치)
  - 목표: 정시(`INTAKE_REMINDER`), 다시 알림(`INTAKE_SNOOZE_REMINDER`), 보호자 미복용(`CAREGIVER_MISSED_ALERT`) 3종 Web Push 알림에 `Medication.groupName` 기반 문구 및 동시간대 프로필+그룹 단위 묶음 발송을 적용하고 `public/sw.js` 하위 호환 페이로드를 유지한다.
  - 구현 결과:
    - **그룹핑·정렬·포맷 공용화 (`IntakeNotificationBatchService`)**:
      - `partitionLogsByGroup`, `buildNotificationPayload`, `buildMedicationLabel`, `buildPayloadData` 헬퍼 및 `BundleKey`·`GroupedNotification` 내부 레코드를 도입하여 3종 알림 로직을 일관되게 통합함.
      - 묶음 키: `INTAKE_REMINDER`·`CAREGIVER_MISSED_ALERT`는 `(profileId, scheduledDateTime.toInstant(), groupName)`, `INTAKE_SNOOZE_REMINDER`는 `(profileId, groupName)`(그룹 내 최대 `snoozeCount` 산출) 기준으로 묶고, 미분류(`groupName == null` 또는 공백) 약물은 개별 단건으로 분리 발송함.
      - 문구 규칙: 그룹 단건 `"[그룹명 · 약품명]"`, 그룹 다건 묶음 `"[그룹명 · 대표약품명 외 N-1건]"`(대표 약물은 `logId` 오름차순 첫 번째 항목), 미분류 단건 `"[약품명]"` 포맷을 적용하고 `instructionsMemo`는 본문에 노출하지 않음.
      - 상태·호환 보장: 묶음 내 모든 `IntakeLog`에 대해 `markReminderSent()`, `markSnoozeReminderSent()`, `markMissed()`를 일괄 호출하고, `tag`(`intake-reminder-group-<repId>` 등) 및 `LinkedHashMap` 기반 `WebPushPayload.data`(`intakeLogId`, `intakeLogIds`, `count`, `groupName`, 선택적 `snoozeCount`)로 `public/sw.js` 호환성과 `groupName == null` NPE 방지를 보장함.
  - 검증 범위 및 결과:
    - `IntakeNotificationBatchServiceTest`에 정시 묶음/미분류 개별/`Instant` 동등성·그룹 단건 케이스, Snooze 묶음(`max snoozeCount`) 케이스, 보호자 미복용 묶음·`MISSED` 일괄 전환·복용 메모 미노출 검증 3종을 추가하고, `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 `BUILD SUCCESSFUL in 25s` (`CLASSES=43, TESTS=190, FAILURES=0, ERRORS=0, SKIPPED=0`) 확인함.
  - 미실행/유의 사항:
    - 실 Web Push VAPID 단말 수신 E2E 확인은 후속 `TASK-P06-QA-01`에서 환경에 맞춰 추가 검증하며, 동일 브랜치에서 `TASK-P06-DEV-03` 일괄 스케줄 등록 구현이 이어서 진행됨.

---

- [x] `TASK-P06-DEV-03` 복수 시간대·다건 스케줄 원자적 일괄 등록 API(`POST /api/v1/profiles/{profileId}/schedules/batch`) 구현
  - 우선순위: P2
  - Phase: 06
  - 담당: DEV
  - 선행 조건: `TASK-P06-PM-01`
  - 완료일: 2026-11-14
  - GitHub Issue: `#12` (`feat/phase06-dev-01-03` 브랜치)
  - 목표: 복수 시간대·다건 스케줄(`1`~`30`건)을 단일 `@Transactional` 경계에서 원자적으로 검증·등록하고 당일 `IntakeLog`를 일괄 보정 생성한다(1건이라도 실패 시 전체 롤백, 기존 단건 `POST .../schedules` 계약 유지).
  - 구현 결과:
    - **요청/응답 DTO (`IntakeScheduleBatchCreateRequest`, `IntakeScheduleBatchCreateResponse`)**: `@NotEmpty`, `@Size(min = 1, max = 30)`, `@Valid` 항목 검증 및 `createdCount`·`schedules`(`IntakeScheduleResponse` 목록, `medicationGroupName` 포함) 응답 구조 구현.
    - **서비스·컨트롤러 (`IntakeScheduleService`, `IntakeScheduleController`)**:
      - 기존 `createSchedule`의 약물 조회·유효성 검증·엔티티 조립·`IntakeLog` 생성 로직을 `findProfileMedicationOrThrow`, `prepareScheduleEntity`, `buildPendingIntakeLog` 공용 헬퍼로 추출해 로직 중복 제거 및 단건 계약 100% 유지.
      - `@Transactional createSchedulesBatch`: `EDITOR` 이상 권한 검증 및 건수(`1`~`30`건) 방어 검증 후, `medicationCache`로 동일 `medicationId` 중복 조회를 방지하면서 전 항목을 선행 검증·조립하고(`MEDICATION_NOT_FOUND` / `SCHEDULE_INVALID_CONFIG` 시 저장 전 예외 및 전체 롤백), 통과 시 `intakeScheduleRepository.saveAll` 및 당일 유효 스케줄 대상 `intakeLogRepository.saveAll` 일괄 보정 수행.
      - `POST /api/v1/profiles/{profileId}/schedules/batch` (`201 Created`, `"복약 스케줄 N건이 일괄 등록되었습니다."`) 매핑 추가.
  - 검증 범위 및 결과:
    - `IntakeScheduleServiceTest`(일괄 등록·동일 약물 조회 재사용·당일 유효 로그 선별 보정, 약물 미존재/설정 오류 시 `saveAll` 미호출, 30건 초과 `COMMON_INVALID_INPUT`), `IntakeScheduleControllerTest`(201 응답, 0건/31건 400 Bean Validation, 서비스 예외 매핑), `DrugMedicationScheduleIntakeIntegrationTest`(실제 DB·보안 컨텍스트에서 `VIEWER` 403 차단, 1건 실패 시 부분 저장 0건 원자적 롤백, 정상 2건 일괄 생성·당일 체크리스트 2건 보정·`medicationGroupName` 전파) 보강.
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 `BUILD SUCCESSFUL in 25s` (`CLASSES=43, TESTS=197, FAILURES=0, ERRORS=0, SKIPPED=0`) 확인함.
  - 미실행/유의 사항:
    - Phase 06 개발 일감(`DEV-01`~`DEV-03`)이 단일 브랜치(`feat/phase06-dev-01-03`)에서 모두 구현되었으며, QA 종합 E2E 회귀 및 로컬 실 PostgreSQL 기동·문서 최종 동기화는 후속 `TASK-P06-QA-01` 및 `TASK-P06-PM-02`에서 수행한다.

---

- [x] `TASK-P06-QA-01` Phase 06 약물 그룹화·묶음 Web Push·일괄 스케줄 등록 E2E 회귀 및 DB 호환 검증
  - 우선순위: P1
  - Phase: 06
  - 담당: QA_DEVOPS
  - 선행 조건: `TASK-P06-DEV-01`, `TASK-P06-DEV-02`, `TASK-P06-DEV-03` (완료)
  - 완료일: 2026-11-14
  - 대상 리비전 / 브랜치: `feat/phase06-dev-01-03` (`cdbaa77`) 기반 `qa/task-p06-qa-01`
  - 목표: 약물 `groupName` CRUD·빈 문자열 해제·`?groupName=` 필터·`/medications/groups`·스케줄/체크리스트/통계 응답 전파, 3종 알림 그룹/묶음 Web Push 페이로드 및 로그 플래그 정합성, `/schedules/batch` 1건 오류 시 전체 롤백·RBAC, 기존 데이터 잔존 로컬 PostgreSQL `ddl-auto: update` 무오류 기동을 통합 E2E 검증한다.
  - 구현 및 검증 내용:
    - **Phase 06 E2E QA 통합 테스트 신설 (`src/test/java/com/phillog/domain/intake/Phase06GroupBundleBatchIntegrationTest.java`)**:
      - 시나리오 1: `groupName` 51자 `400 COMMON_INVALID_INPUT` 차단, 공백 트리밍(`"  비염약  "` -> `"비염약"`)/공백 `null` 저장, `GET .../medications/groups`(`activeOnly` 분기, 오름차순, `VIEWER` 허용/`403` 차단), `?groupName=` 필터 시 타 그룹 활성 약물과의 DUR 교차 경고(`CONCOMITANT_CONTRAINDICATION`) 누락 방지, `?groupName=`(빈 문자열) 미분류 필터, `PATCH` 생략 유지/`""` 해제/비활성화 분기 및 스케줄·체크리스트·순응도 통계 응답(`medicationGroupName`/`groupName`) 전파 E2E 검증.
      - 시나리오 2: `POST .../schedules/batch` 빈 배열(`400`)·31건 초과(`400`)·`VIEWER`(`403`) 차단, 타 프로필 약물 혼입(`404 MEDICATION_NOT_FOUND`) 및 `endDate < startDate`(`400 SCHEDULE_INVALID_CONFIG`) 시 스케줄/당일 `IntakeLog` 부분 저장 `0건` 원자적 롤백 검증, `CAREGIVER_EDITOR` 권한 30건 경계 일괄 등록(당일 29건 + 내일 시작 1건 -> 당일 `IntakeLog` 29건 선별 보정) 검증.
      - 시나리오 3: 실 JPA/H2 + `IntakeNotificationBatchService` + Virtual Threads `WebPushNotificationService` 기반 3종 알림(`INTAKE_REMINDER`, `INTAKE_SNOOZE_REMINDER`, `CAREGIVER_MISSED_ALERT`) 동시간대·그룹 단위 묶음(`"[비염약 · 코싹정 외 1건]"`)·단건(`"[혈압약 · 노바스크]"`)·미분류 개별 발송(`"[비타민D]"`, `"[유산균]"`), `instructionsMemo` 비노출, 묶음 내 로그 상태 플래그(`reminderSent`, `snoozeReminderSent`, `MISSED`) 일괄 갱신, `INTAKE_SNOOZE_REMINDER` 시간 무관 `(profileId, groupName)` 묶음 및 최대 `snoozeCount` 산출, `receiveMissedAlert=true` 보호자 필터링 및 Jackson 3 `JsonMapper` `sw.js` 호환 JSON 직렬화 검증.
    - **전체 Gradle 빌드·테스트 검증**: `.\gradlew.bat clean test check --no-daemon` 실행 결과 `BUILD SUCCESSFUL in 29s` (JUnit XML 집계 **44개 테스트 클래스, 200개 테스트 케이스, 실패 0, 오류 0, 건너뜀 0**).
    - **기존 데이터 보유 로컬 PostgreSQL `ddl-auto: update` 마이그레이션 & 실 HTTP E2E 스모크 검증**:
      - 운영 데이터 복제본(`phillog_qa_p06`, `medications` 33건에서 `group_name` 컬럼 및 `idx_medications_profile_active_group` 인덱스를 사전 삭제해 Phase 05 상태 재현)에 `bootRun --args="--server.port=18080 --spring.datasource.url=jdbc:postgresql://localhost:5432/phillog_qa_p06"` 기동(3.498초) 결과 DDL 오류·경고 0건, `group_name character varying(50)` 및 `idx_medications_profile_active_group` 자동 생성과 기존 33건 데이터 무손실 유지 확인.
      - 실 PostgreSQL·Redis 연동 라이브 서버(`http://localhost:18080`) 대상 `live_p06_verify.ps1` 실행 결과 `ALL_LIVE_P06_E2E_PASSED`(회원가입 201, 51자 400, 그룹 CRUD·해제·정렬·필터, 일괄 스케줄 롤백 `404`/`0건` 및 2건 등록 201, 체크리스트/통계 50.0% 전파, 로그아웃 후 임시 DB/Redis 키 정리 완료).
      - 기본 로컬 `phillog` DB(`users` 46, `profiles` 63, `medications` 33, `intake_schedules` 34, `intake_logs` 62) 대상 `bootRun --args="--server.port=18080"` 추가 기동(3.589초) 및 `/api/health` `200 OK` 확인 후 임시 18080 프로세스 종료(기존 8080 IDE 서버 무간섭).
  - 미실행/유의 사항:
    - 실제 브라우저/OS 단말 VAPID 푸시 송수신은 `WebPushSender` Mock 격리(`VapidWebPushSender` 직렬화 포맷은 Jackson 3 `JsonMapper` 검증 완료) 범위까지 검증했으며, `FEATURES.md` 기능 카탈로그/`README.md`/`front/.md/docs/*` 최종 릴리스 동기화는 후속 `TASK-P06-PM-02`에서 수행한다.

---

- [x] `TASK-P06-PM-02` Phase 06 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 `BACKEND_RECOMMENDATIONS.md` 최종 동기화
  - 완료일: 2026-11-14
  - 담당: PM | 우선순위: P1 | Phase: 06 | 선행 조건: `TASK-P06-QA-01`
  - 목표: `TASK-P06-DEV-01~03` 및 `TASK-P06-QA-01` 완료 산출물 검수 후 39개 API 명세·실제 구현 일치 점검, `FEATURES.md`·`README.md` 릴리스 반영, `front/.md/docs/*` 최종 구현 완료 상태 갱신 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) `완료(Resolved)` 전환을 완료한다.
  - 작업 상세 결과:
    - **명세-구현 일치 검수 (`git diff 7845a47..fbfcf3d`)**: `Medication`, `MedicationRepository`, `MedicationController`, `MedicationService`, `MedicationCreateRequest`, `MedicationUpdateRequest`, `MedicationResponse`, `IntakeScheduleController`, `IntakeScheduleService`, `IntakeScheduleBatchCreateRequest`, `IntakeScheduleBatchCreateResponse`, `IntakeScheduleResponse`, `IntakeLogItemResponse`, `MedicationAdherenceResponse`, `IntakeStatisticsService`, `IntakeNotificationBatchService`의 구현이 Phase 06 `SRS.md`·`API_SPEC.md` v1.2.0 계약과 100% 일치함을 대조 검수함. 특히 `?groupName=` 필터 시에도 `activePeersPool`은 비필터 유지하여 그룹 간 DUR 경고가 누락되지 않음을 확인했고, `IntakeNotificationBatchService`의 `WebPushPayload.data`(`intakeLogIds`, `count`, `groupName` 상시 포함 및 ungrouped 시 `null`, `INTAKE_SNOOZE_REMINDER` 시 `snoozeCount` 포함, 그룹 스누즈 태그 `intake-snooze-group-{repId}-{maxSnoozeCount}`) 실제 구현 동작을 명세에 정밀 반영함.
    - **백엔드 문서·릴리스 카탈로그 갱신**: `SRS.md` 헤더 `관련 작업 ID`에 `TASK-P06-PM-02`를 반영하고, `API_SPEC.md`(v1.2.0, 39개 엔드포인트)에서 Phase 06 `예정`/`대기` 임시 문구를 전면 제거해 구현·QA 완료(`44개 클래스 / 200개 테스트`) 기준 확정 명세로 전환함. `FEATURES.md`의 `Medication`·`IntakeSchedule`·`IntakeLog`·`Scheduler`·`Statistics` 기능 항목을 `TASKS_PHASE_06.md` 기준 최신화하고 `2026-11-14` Phase 06 변경 로그를 확장함. `README.md` Roadmap에 `Phase 06: 약물 그룹화 · 그룹/묶음 Web Push 알림 · 일괄 스케줄 등록 (완료)`를 반영함.
    - **프론트엔드 문서 최종 동기화 (`front/.md/docs/*`)**: [API_SPEC.md](file:///C:/dev/work/phil-log/front/.md/docs/API_SPEC.md)를 백엔드 확정본과 동일 버전(`SRS.md` → `FRONTEND_HANDOFF.md` 참조 치환 3줄 외 100% 일치)으로 동기화하고, [FRONTEND_HANDOFF.md](file:///C:/dev/work/phil-log/front/.md/docs/FRONTEND_HANDOFF.md)·[PROJECT_OVERVIEW.md](file:///C:/dev/work/phil-log/front/.md/docs/PROJECT_OVERVIEW.md)를 Phase 06 구현 및 QA 완료 기준(v1.2.0)으로 갱신했으며, [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 상태를 `완료 (Resolved — Phase 06 백엔드 구현 및 E2E QA 검증 완료)`로 최종 전환함.
    - **WBS 및 보관 마감**: `TASK-P06-PM-02` 원문을 `TASKS_PHASE_06.md`에 보관하고, `TASKS.md` Backlog를 비운 뒤 `Recent Completions`를 최근 5개 완료 항목(`PM-02`, `QA-01`, `DEV-03`, `DEV-02`, `DEV-01`)으로 유지함.
  - 검증 결과:
    - Phase 06 관련 백엔드·프론트엔드 문서 10종 UTF-8 인코딩 및 CJK·치환문자(`U+FFFD`) 0건, Markdown 링크 실존 여부, 양방향 `API_SPEC.md` 39개 엔드포인트 및 3줄 참조 치환 외 완전 일치, `FEATURES.md` 내 백엔드 Java 소스 파일 실존 여부, `TASKS_PHASE_06.md` 6건(`PM-01`, `DEV-01~03`, `QA-01`, `PM-02`) 보관 및 `TASKS.md` `Recent Completions` 5건 제한 준수, `git status` 기준 제품 소스 코드 무변경 검증 완료. (Gradle 빌드·통합 테스트 `44개 클래스 / 200개 케이스` 통과 및 실 PostgreSQL `ddl-auto: update`·E2E 검증은 선행 `TASK-P06-QA-01` HEAD `fbfcf3d`에서 수행되어 코드 변경 없이 계승됨.)
