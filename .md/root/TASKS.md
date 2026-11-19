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

(현재 대기 중인 작업 없음)

### [QA / DevOps]

- [ ] `TASK-P08-QA-01` Phase 08 회원탈퇴(옵션 A)·비밀번호 변경·일괄 복약 체크(`batch-status`) 및 `CAREGIVER_TAKEN_ALERT` 통합 E2E QA 검증
  - 우선순위: P1 | Phase: 08 | 담당: QA / DevOps | 선행 조건: `TASK-P08-DEV-01`, `TASK-P08-DEV-02`
  - 목표: `TASK-P08-DEV-01`~`DEV-02` 전체 구현에 대해 회원탈퇴 후 공유 보호자/타인 프로필 데이터 무결성(`checkedByUser` NULL 보존)·재가입 가능 여부, 비밀번호 변경 후 기존 세션 무효화, `batch-status` 멱등성·수량 정합성·RBAC, `CAREGIVER_TAKEN_ALERT` 수신자 필터링 및 전체 회귀 테스트를 종합 검증한다.
  - 완료 기준 (DoD):
    - `.\gradlew.bat clean test check --no-daemon` 전체 테스트 클래스·케이스 100% 통과 (실패·오류·건너뜀 0건)
    - E2E 시나리오(회원탈퇴 후 타인 체크 이력 보존, 일괄 체크 + 대리 복약 푸시 수신자 검증) 통과 및 `FEATURES.md` 기능 카탈로그 초안 반영 완료

### [PM]

- [ ] `TASK-P08-PM-02` Phase 08 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - 우선순위: P1 | Phase: 08 | 담당: PM | 선행 조건: `TASK-P08-QA-01`
  - 목표: `TASK-P08-DEV-01~02` 및 `TASK-P08-QA-01` 완료 산출물 검수 후 명세-구현 일치 점검, `FEATURES.md`·`README.md` 릴리스 반영, `front/.md/docs/*` 최종 구현 완료 상태 갱신 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 4절 `완료(Resolved)` 전환을 완료한다.
  - 완료 기준 (DoD):
    - `TASKS_PHASE_08.md` 원문 보관 누락 없음 및 `Recent Completions` 5개 제한 준수 확인
    - `FEATURES.md`·`README.md` 및 `front/.md/docs/*` 4종(실존 파일·링크·UTF-8·CJK) 최종 무결성 검증 완료

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P08-DEV-02` 일괄 복약 상태 체크(`PATCH .../intake-logs/batch-status`) 및 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT`) 구현 (완료일: 2026-11-19, GitHub Issue #21)
  - 핵심 결과: `IntakeBatchStatusUpdateRequest`·`IntakeBatchStatusItemResponse`·`IntakeBatchStatusUpdateResponse`, `IntakeLogRepository.findAllWithDetailsByIdInAndProfileId`, `IntakeLogService.batchUpdateIntakeStatus` 및 `IntakeLogController.batchUpdateIntakeStatus`를 구현함. `1`~`30`건 `logIds` 중복 제거, 미존재/타 프로필 포함 시 `404 INTAKE_LOG_NOT_FOUND` 전체 롤백, 기 동일 상태 항목 멱등 건너뜀(`alreadyUpdated = true`, 수량 불변)을 보장하고, 단건·일괄 `TAKEN` 신규 전이 시 체크 본인을 제외한 소유자 및 `ACCEPTED`(`receiveMissedAlert = true`) 보호자에게 `CAREGIVER_TAKEN_ALERT` Web Push를 비동기 발송하도록 구현함.
  - 검증 범위: `IntakeLogServiceTest`, `IntakeLogControllerTest`, `Phase06GroupBundleBatchIntegrationTest`, `NotificationSchedulerStatisticsIntegrationTest` 추가·보강 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 45개 테스트 클래스 224개 케이스 100% 통과(통과 224, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_08.md](archive/TASKS_PHASE_08.md)

- [x] `TASK-P08-DEV-01` 회원탈퇴(`DELETE /api/v1/users/me`, 옵션 A Hard Delete + FK 정리) 및 `LOCAL` 비밀번호 변경(`PATCH /api/v1/users/me/password`) 구현 (완료일: 2026-11-19, GitHub Issue #20)
  - 핵심 결과: `ErrorCode`에 `USER_PASSWORD_MISMATCH`·`USER_PASSWORD_CHANGE_NOT_ALLOWED`(총 25개)를 추가하고, `PATCH /api/v1/users/me/password`(`LOCAL` 현재 비밀번호 검증 + `BCrypt` 해시 갱신 + Redis Refresh Token 폐기, 소셜 계정 `400` 차단) 및 `DELETE /api/v1/users/me`(`LOCAL` 비밀번호 검증/소셜 즉시 탈퇴, 타인 프로필 `IntakeLog.checkedByUser = NULL` 해제 → 소유 프로필 하위 데이터 삭제 → 공유 `ProfileShare`·`PushSubscription`·`User` 물리 삭제 + Redis 토큰 폐기 및 `refresh_token` 쿠키 `Max-Age=0` 만료)를 구현함.
  - 검증 범위: `GlobalExceptionHandlerTest`, `UserServiceTest`, `AuthAndUserControllerSecurityTest`, `AuthAndProfileRbacIntegrationTest` 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 45개 테스트 클래스 224개 케이스 100% 통과(통과 224, 실패 0, 오류 0, 건너뜀 0) 확인 완료.
  - 원문 링크: [TASKS_PHASE_08.md](archive/TASKS_PHASE_08.md)

- [x] `TASK-P08-PM-01` Phase 08 계정 라이프사이클 완성(회원탈퇴 옵션 A·비밀번호 변경) 및 일괄 복약 체크(`batch-status`)·대리 복약 완료 알림(`CAREGIVER_TAKEN_ALERT`) 기획, `SRS`/`API_SPEC` v1.4.0 개정, WBS 할당 및 프론트 문서 동기화 (완료일: 2026-11-18)
  - 핵심 결과: 미구현 기본 계정 기능(회원탈퇴 옵션 A Hard Delete + FK 정리, `LOCAL` 비밀번호 변경)과 주제 중심 확장(일괄 복약 체크 `batch-status`, `CAREGIVER_TAKEN_ALERT` 대리 복약 완료 알림)을 `SRS.md` v1.4.0 및 `API_SPEC.md` v1.4.0(42개 엔드포인트, 25개 `ErrorCode`)에 확정 반영하고, Phase 08 WBS(`DEV-01~02`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 4종 동기화를 완료함.
  - 검증 범위: 관련 문서 UTF-8(No BOM)·CJK/치환문자 0건·링크 실존 검증, 양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치, `TASKS_PHASE_08.md` 보관 및 `Recent Completions` 5건 제한 준수, 제품 소스 코드 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_08.md](archive/TASKS_PHASE_08.md)

- [x] `TASK-P07-PM-02` Phase 07 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화 (완료일: 2026-11-15)
  - 핵심 결과: `TASK-P07-DEV-01~03` 및 `TASK-P07-QA-01` 완료 산출물과 명세-구현 정합성을 검수하고, `README.md` Phase 07 로드맵·`FEATURES.md` 변경 이력 반영, 양방향 `API_SPEC.md`·`FRONTEND_HANDOFF.md`·`PROJECT_OVERVIEW.md` 구현 완료 상태 현행화 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 4절 `완료(Resolved)` 전환을 완료함.
  - 검증 범위: `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 45개 클래스 / 212개 테스트 통과 재확인 및 관련 문서 10종 UTF-8·CJK 0건·링크·`API_SPEC.md` 정합성·`TASKS_PHASE_07.md` 원문 보관·`Recent Completions` 5건 제한·제품 소스 코드 무변경 검증 완료.
  - 원문 링크: [TASKS_PHASE_07.md](archive/TASKS_PHASE_07.md)

- [x] `TASK-P07-QA-01` Phase 07 외부 API 3단계 선택적 조회·DUR 8종 병렬 속도·SWR 폴백·Graceful Shutdown 및 오프라인 큐 재전송 통합 QA 검증 (완료일: 2026-11-15)
  - 핵심 결과: `Phase07TieredDrugSwrResilienceIntegrationTest`를 신설하여 Tier 1 검색 요약 선캐싱(`isLightweightSummary=true`) → Tier 2 다건 `dur-check`·약물 등록 Virtual Threads 경량 병렬 동기화(허가상세 XML·`e약은요` 생략) → Tier 3 상세 지연 로드(중복 이미지·DUR 호출 생략), 만료 캐시 SWR 즉시 반환·백그라운드 비동기 갱신·In-Flight 중복 방지·외부 장애 폴백, 배치 `MISSED` 전환 연동 오프라인 복약 체크 큐(`Option 2-B`) 재전송·과거 `actualTakenAt` 보존·다중 기기 중복 `400` 방어를 E2E로 검증함. 로컬 PostgreSQL·Redis·식약처 OpenAPI 연동 실서버 스모크 검증을 통해 Tier 1~3 DB 상태 전이, SWR 즉시 응답(`23ms`) 후 백그라운드 갱신(`800ms`), 오프라인 큐 재전송을 실증함.
  - 검증 범위: `.\gradlew.bat clean test check --no-daemon` 전체 45개 테스트 클래스 / 212개 테스트 케이스 100% 통과(실패·오류·건너뜀 0건) 및 로컬 PostgreSQL·Redis 연동 실서버 E2E 스모크 검증 완료.
  - 원문 링크: [TASKS_PHASE_07.md](archive/TASKS_PHASE_07.md)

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
