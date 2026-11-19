# TASKS_PHASE_08.md - Phase 08 Completed Tasks Archive

- **Phase**: 08 (계정 라이프사이클 완성 · 일괄 복약 체크 · 가족 대리 복약 완료 실시간 알림)
- **관련 문서**: [TASKS.md](../TASKS.md) | [FEATURES.md](../FEATURES.md) | [SRS.md](../../docs/SRS.md) | [API_SPEC.md](../../docs/API_SPEC.md)

---

- [x] `TASK-P08-PM-01` Phase 08 계정 라이프사이클 완성(회원탈퇴 옵션 A·비밀번호 변경) 및 일괄 복약 체크(`batch-status`)·대리 복약 완료 알림(`CAREGIVER_TAKEN_ALERT`) 기획, `SRS`/`API_SPEC` v1.4.0 개정, WBS 할당 및 프론트 문서 동기화
  - 완료일: 2026-11-18
  - 담당: PM | 우선순위: P1 | Phase: 08 | 선행 조건: `TASK-P07-PM-02`
  - 목표: 미구현 기본 계정 기능인 회원탈퇴(옵션 A: Hard Delete + FK 안전 정리)와 `LOCAL` 비밀번호 변경을 설계하고, 필로그 핵심 주제(복약 혼선·이중 투약 방지 및 공동 간병 케어)를 강화하는 일괄 복약 상태 체크(`batch-status`) 및 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT`)을 `SRS.md`·`API_SPEC.md` v1.4.0에 반영하여 Phase 08 WBS(`DEV-01~02`, `QA-01`, `PM-02`) 할당 및 프론트엔드 전달 문서 동기화를 완료한다.
  - 완료 기준 (DoD):
    - `SRS.md` v1.4.0(`5.10`절 회원탈퇴 FK 정리 순서·비밀번호 변경·`batch-status` 멱등 건너뜀·`CAREGIVER_TAKEN_ALERT` 발송 규칙) 및 `API_SPEC.md` v1.4.0(42개 엔드포인트, 25개 표준 `ErrorCode`) 개정 완료
    - `front/.md/docs/*` 4종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`, `BACKEND_RECOMMENDATIONS.md`) 동기화 완료
    - `TASKS.md` Phase 08 백로그(`DEV-01~02`, `QA-01`, `PM-02`) 등록, `TASKS_PHASE_08.md` 원문 보관 및 `Recent Completions` 5개 제한 준수
    - 수정·신규 문서 전체 UTF-8 인코딩, CJK/치환문자(`U+FFFD`) 0건, Markdown 링크 실존 및 제품 소스 코드 무변경 확인 완료
  - 작업 상세 결과:
    - **현황 진단 및 요구사항 확정**:
      - 기존 인증/회원 구현 점검 결과 회원가입·로그인·OAuth2·토큰 재발급·로그아웃·내 정보 조회/수정은 구현되어 있으나 **회원탈퇴**와 **비밀번호 변경**이 미구현 상태임을 확인하고, 사용자 승인 하에 **옵션 A(Hard Delete + FK 정리)** 와 **패키지 2**를 Phase 08 범위로 확정함.
      - **신규 `ErrorCode` 2종**: `USER_PASSWORD_MISMATCH`(`400`), `USER_PASSWORD_CHANGE_NOT_ALLOWED`(`400`) 추가(총 25개).
      - **신규 엔드포인트 3종(총 42개)**: `PATCH /api/v1/users/me/password`, `DELETE /api/v1/users/me`, `PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status` 명세 확정.
      - **실시간 대리 복약 완료 알림**: `TAKEN` 신규 전이 시 `receiveMissedAlert == true`인 공유 보호자·소유자(체크 본인 제외)에게 `CAREGIVER_TAKEN_ALERT` Web Push 비동기 발송 규격 확정.
    - **명세 개정 및 WBS 할당**: [SRS.md](../../docs/SRS.md) v1.4.0, [API_SPEC.md](../../docs/API_SPEC.md) v1.4.0, 프론트엔드 `front/.md/docs/*` 4종 동기화 및 [TASKS.md](../TASKS.md) Phase 08 백로그 등록 완료.
  - 검증 결과:
    - 관련 문서 UTF-8(No BOM)·CJK/치환문자 0건·깨진 링크 0건, 양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치, `TASKS.md` `Recent Completions` 5건 제한 준수 및 제품 소스 코드 무변경 확인 완료.

---

- [x] `TASK-P08-DEV-01` 회원탈퇴(`DELETE /api/v1/users/me`, 옵션 A Hard Delete + FK 정리) 및 `LOCAL` 비밀번호 변경(`PATCH /api/v1/users/me/password`) 구현
  - 완료일: 2026-11-19 | GitHub Issue: #20
  - 담당: DEV | 우선순위: P1 | Phase: 08 | 선행 조건: `TASK-P08-PM-01`
  - 목표: [SRS.md](../../docs/SRS.md) 5.10절 및 [API_SPEC.md](../../docs/API_SPEC.md) 1.3·4.7·4.8절에 따라 `USER_PASSWORD_MISMATCH`, `USER_PASSWORD_CHANGE_NOT_ALLOWED` 에러 코드를 추가하고, `LOCAL` 계정 비밀번호 변경(현재 비밀번호 검증 + `BCrypt` 갱신 + Redis Refresh Token 폐기) 및 회원탈퇴(타인 프로필 `IntakeLog.checkedByUser = null` 해제 → 소유 `Profile` 하위 데이터 → 공유 `ProfileShare`/`PushSubscription`/`User` 물리 삭제 + Redis/쿠키 만료)를 구현한다.
  - 완료 기준 (DoD):
    - `PATCH /api/v1/users/me/password` (`LOCAL` 성공/불일치 `400`/소셜 계정 차단 `400` 및 Redis Refresh Token 폐기) 단위·통합 테스트 통과
    - `DELETE /api/v1/users/me` (`LOCAL` 비밀번호 검증, 소셜 즉시 탈퇴, 타인 프로필 `checkedByUser = null` 보존, 소유 프로필·약물·스케줄·로그·공유·구독 연쇄 삭제 및 쿠키 만료) 후속 `GET /api/v1/users/me`·`POST /api/v1/auth/refresh` 거부 검증 및 전체 테스트 통과
  - 작업 상세 결과:
    - **표준 에러 코드 2종 추가**: `ErrorCode`에 `USER_PASSWORD_MISMATCH`(`400 Bad Request`), `USER_PASSWORD_CHANGE_NOT_ALLOWED`(`400 Bad Request`)를 추가하여 총 25개 표준 에러 카탈로그를 완성함.
    - **`LOCAL` 비밀번호 변경(`PATCH /api/v1/users/me/password`)**: `User.updatePasswordHash`, `UserPasswordChangeRequest`, `UserService.changePassword`, `UserController.changePassword`를 구현함. 소셜 계정은 `400 USER_PASSWORD_CHANGE_NOT_ALLOWED`로 차단하고, `LOCAL` 계정은 현재 비밀번호 검증(불일치 시 `400 USER_PASSWORD_MISMATCH`) 후 `BCrypt` 해시 갱신 및 `refreshTokenRepository.deleteByUserId`를 통한 기존 Refresh Token 즉시 폐기를 구현함.
    - **회원탈퇴(`DELETE /api/v1/users/me`, 옵션 A Hard Delete + FK 정리)**: `UserWithdrawRequest`, `IntakeLogRepository.clearCheckedByUserId`(`@Modifying(flushAutomatically = true, clearAutomatically = true)`), `ProfileShareRepository.deleteBySharedUserId`, `PushSubscriptionRepository.deleteByUserId`, `UserService.withdrawMe`, `UserController.withdrawMe`를 구현함. 단일 `@Transactional` 내에서 타인 프로필 `IntakeLog.checkedByUser = NULL` 해제(복약 이력 보존) → 소유 `Profile` 하위(`IntakeLog` → `IntakeSchedule` → `Medication` → `ProfileShare` → `Profile`) 삭제 → 공유받은 `ProfileShare`·`PushSubscription`·`User` 물리 삭제 및 Redis 토큰 폐기·`refresh_token` 쿠키(`Max-Age=0`) 만료를 구현함.
  - 검증 결과:
    - `GlobalExceptionHandlerTest`(25개 에러 코드), `UserServiceTest`, `AuthAndUserControllerSecurityTest`, `AuthAndProfileRbacIntegrationTest` 추가 및 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 **45개 테스트 클래스 / 224개 테스트 케이스 100% 통과** 확인 완료.

---

- [x] `TASK-P08-DEV-02` 일괄 복약 상태 체크(`PATCH .../intake-logs/batch-status`) 및 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT`) 구현
  - 완료일: 2026-11-19 | GitHub Issue: #21
  - 담당: DEV | 우선순위: P1 | Phase: 08 | 선행 조건: `TASK-P08-PM-01`
  - 목표: [SRS.md](../../docs/SRS.md) 5.10절 및 [API_SPEC.md](../../docs/API_SPEC.md) 9.2·9.2-1·10.4절에 따라 `1`~`30`건 다건 복약 상태를 단일 `@Transactional`로 일괄 변경(미존재/타 프로필 `404` 전체 롤백, 기 동일 상태 멱등 건너뜀 `alreadyUpdated = true`로 수량 중복 차감 방지)하고, 단건/일괄 `TAKEN` 신규 전이 시 체크 본인을 제외한 `receiveMissedAlert = true` 보호자·소유자에게 `CAREGIVER_TAKEN_ALERT` Web Push를 비동기 발송하도록 구현한다.
  - 완료 기준 (DoD):
    - `PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status` 1~30건 경계·중복 ID 제거·기 동일 상태 멱등 건너뜀·잔여 수량 1회 차감/복원·타 프로필/미존재 `404` 전체 롤백 단위·통합 테스트 통과
    - 단건 및 일괄 `TAKEN` 신규 전이 시 `CAREGIVER_TAKEN_ALERT` 페이로드(`intakeLogId`, `intakeLogIds`, `count`, `groupName`, `checkedByUserName`), 본인 제외·`receiveMissedAlert = false` 제외 필터링 검증 통과
  - 작업 상세 결과:
    - **일괄 복약 상태 체크(`PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status`)**: `IntakeBatchStatusUpdateRequest`, `IntakeBatchStatusItemResponse`, `IntakeBatchStatusUpdateResponse`, `IntakeLogRepository.findAllWithDetailsByIdInAndProfileId`, `IntakeLogService.batchUpdateIntakeStatus`, `IntakeLogController.batchUpdateIntakeStatus`를 구현함. 요청 순서 유지 중복 ID 제거(`LinkedHashSet`), 미존재/타 프로필 `logId` 포함 시 `404 INTAKE_LOG_NOT_FOUND` 전체 롤백, 이미 동일 상태인 항목의 멱등 건너뜀(`alreadyUpdated = true`, 수량 불변) 및 신규 전이 항목에 한한 잔여 수량 차감/복원을 구현함.
    - **가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT`)**: `IntakeLogService.dispatchCaregiverTakenAlert`를 구현하여 단건(`updateIntakeStatus`) 및 일괄(`batchUpdateIntakeStatus`)에서 `TAKEN`으로 실제 신규 전이된 기록이 1건 이상일 때 프로필 소유자 및 `ACCEPTED` + `receiveMissedAlert = true` 공유 보호자(단, 체크 수행자 본인 `checker` 제외)에게 단건(`intake-taken-{logId}`, `"[<그룹명 · >약품명]"`) 또는 다건 묶음(`intake-taken-group-{repLogId}`, `"[<대표 약품명> 외 <N-1>건]"`) 포맷의 `CAREGIVER_TAKEN_ALERT` Web Push를 비동기 발송하도록 구현함.
  - 검증 결과:
    - `IntakeLogServiceTest`, `IntakeLogControllerTest`, `Phase06GroupBundleBatchIntegrationTest`, `NotificationSchedulerStatisticsIntegrationTest` 검증 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 **45개 테스트 클래스 / 224개 테스트 케이스 100% 통과**(통과 224, 실패 0, 오류 0, 건너뜀 0) 확인 완료.

---

- [x] `TASK-P08-QA-01` Phase 08 회원탈퇴(옵션 A)·비밀번호 변경·일괄 복약 체크(`batch-status`) 및 `CAREGIVER_TAKEN_ALERT` 통합 E2E QA 검증
  - 완료일: 2026-11-19
  - 담당: QA / DevOps | 우선순위: P1 | Phase: 08 | 선행 조건: `TASK-P08-DEV-01`, `TASK-P08-DEV-02`
  - 목표: `TASK-P08-DEV-01`~`DEV-02` 전체 구현에 대해 회원탈퇴 후 공유 보호자/타인 프로필 데이터 무결성(`checkedByUser` NULL 보존)·재가입 가능 여부, 비밀번호 변경 후 기존 세션 무효화, `batch-status` 멱등성·수량 정합성·RBAC, `CAREGIVER_TAKEN_ALERT` 수신자 필터링 및 전체 회귀 테스트를 종합 검증한다.
  - 완료 기준 (DoD):
    - `.\gradlew.bat clean test check --no-daemon` 전체 테스트 클래스·케이스 100% 통과 (실패·오류·건너뜀 0건)
    - E2E 시나리오(회원탈퇴 후 타인 체크 이력 보존, 일괄 체크 + 대리 복약 푸시 수신자 검증) 통과 및 `FEATURES.md` 기능 카탈로그 초안 반영 완료
  - 작업 상세 결과:
    - **Phase 08 전담 E2E 통합 테스트(`Phase08AccountLifecycleBatchIntakeAlertIntegrationTest`) 신설 및 검증**:
      - `src/test/java/com/phillog/domain/intake/Phase08AccountLifecycleBatchIntakeAlertIntegrationTest.java`에 3대 엔드투엔드 통합 시나리오를 구현함.
      - **시나리오 1 (`LOCAL` 비밀번호 변경 후 세션 무효화·양방향 FK 정리 회원탈퇴 및 동일 계정 재가입)**: `PATCH /api/v1/users/me/password` 입력 경계(8자 미만 `400 COMMON_INVALID_INPUT`)·불일치(`400 USER_PASSWORD_MISMATCH`)·소셜 계정 차단(`400 USER_PASSWORD_CHANGE_NOT_ALLOWED`)·정상 변경(`200 OK`) 후 기존 `refresh_token` 쿠키 재발급 차단(`401 AUTH_REFRESH_TOKEN_EXPIRED`) 및 구 비밀번호 로그인 차단(`401 AUTH_INVALID_CREDENTIALS`)을 검증함. 이어서 양방향 프로필 공유(소유자 `"어머니"` 프로필에 `LOCAL`·`KAKAO` 보호자가 대리 체크 수행 + 반대로 탈퇴 예정 보호자 소유 `"아버지"` 프로필에 소유자가 대리 체크 수행) 상태에서 `DELETE /api/v1/users/me` 실행 시 탈퇴 회원의 소유 프로필·하위 약물/스케줄/로그·공유·푸시 구독·회원이 전량 물리 삭제되고, 타인(`"어머니"`) 프로필의 복약 기록은 `status`(`TAKEN`/`SKIPPED`)·`actualTakenAt`·`note`·잔여 수량(`29.00`)·통계가 보존된 채 `checkedByUser`(`checkedByUserName`)만 `null`로 안전하게 해제되며, 탈퇴한 동일 이메일(`LOCAL`) 및 동일 소셜 식별자(`KAKAO`)로 재가입(`201 Created`, `isNewUser = true`)이 정상 성공함을 검증함.
      - **시나리오 2 (`PATCH .../intake-logs/batch-status` 경계·중복 제거·혼합 상태 멱등 건너뜀·수량 정합성·404 전체 롤백·RBAC)**: 빈 배열(`0`건) 및 `31`건 초과(`400 COMMON_INVALID_INPUT`), `SNOOZED`/`MISSED` 목표 상태(`400 INTAKE_INVALID_STATUS_TRANSITION`), `VIEWER`·회수된 보호자(`REVOKED`)·제3자(`403 PROFILE_ACCESS_DENIED`), 타 프로필 소속 `logId` 혼입 시 `404 INTAKE_LOG_NOT_FOUND` 원자적 전체 롤백(선행 항목 상태·수량 불변)을 검증함. 또한 `[이미 TAKEN, MISSED, SKIPPED, SNOOZED, 중복 ID]` 혼합 일괄 `TAKEN` 요청 시 중복 제거·기 동일 상태 `alreadyUpdated = true` 멱등 건너뜀(`skippedCount = 1`, 수량 불변)·신규 전이 3건 수량 1회 차감 및 `lowStockWarning` 전환, 일괄 `SKIPPED`/`PENDING` 롤백 시 `TAKEN` 출신 항목만 수량이 복원(`SKIPPED -> PENDING` 수량 불변)됨과 최대 허용 경계 `30`건 일괄 처리를 검증함.
      - **시나리오 3 (`CAREGIVER_TAKEN_ALERT` 수신자 정밀 필터링 및 단건/묶음 페이로드 정합성)**: 단건 및 일괄 `TAKEN` 신규 전이 시 체크 수행자 본인(`checker`), `receiveMissedAlert = false` 보호자, 미수락(`PENDING`) 초대, 공유 회수(`REVOKED`) 보호자를 모두 제외하고 프로필 소유자 및 `ACCEPTED & receiveMissedAlert = true` 보호자에게만 발송됨을 검증함. 역순 `logIds` 요청 시에도 `logId` 오름차순 대표 항목 선정(`intake-taken-group-{repLogId}`), 공통 그룹 시 `data.groupName` 유지 vs 이종 그룹/미분류 혼합 시 `data.groupName = null`, 단건 미분류(`intake-taken-{logId}`, `"[약품명]"`), 전 항목 `alreadyUpdated = true`(`updatedCount == 0`) 시 푸시 미발송(`0회`)을 검증함.
    - **로컬 PostgreSQL 18 + Redis 실서버(`--server.port=18080`) E2E 스모크 검증**:
      - `LOCAL` 비밀번호 변경 직후 Redis Refresh Token 즉시 폐기(`POST /api/v1/auth/refresh` -> `401`), `batch-status` 중복 ID 제거 및 멱등 건너뜀(`updatedCount=1, skippedCount=1`), 회원탈퇴 시 실제 PostgreSQL 외래 키 제약 하에서 `intake_logs.checked_by_user_id IS NULL = t`(`status = TAKEN`, `note` 보존) 정리 및 소유 데이터 물리 삭제, 동일 이메일 즉시 재가입(`201 Created`)을 실증한 뒤 임시 QA 데이터를 전량 정리함.
    - **`FEATURES.md` 기능 카탈로그 및 변경 이력 반영**: `System / Common`(25개 표준 `ErrorCode`), `Auth & User`(비밀번호 변경·회원탈퇴 옵션 A), `IntakeLog`(`batch-status` 일괄 상태 전이 및 `CAREGIVER_TAKEN_ALERT`) 명세와 `2026-11-19`/`2026-11-18` 변경 이력을 최신화함.
  - 검증 결과:
    - `.\gradlew.bat clean test check --no-daemon` 실행 결과 전체 **46개 테스트 클래스 / 227개 테스트 케이스 100% 통과**(통과 227, 실패 0, 오류 0, 건너뜀 0).
    - `src/main/java` 프로덕션 코드 변경 0건 및 로컬 PostgreSQL·Redis 연동 실서버 스모크 검증 통과 확인 완료.

---

- [x] `TASK-P08-PM-02` Phase 08 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - 완료일: 2026-11-19
  - 담당: PM | 우선순위: P1 | Phase: 08 | 선행 조건: `TASK-P08-QA-01`
  - 목표: `TASK-P08-DEV-01~02` 및 `TASK-P08-QA-01` 완료 산출물 검수 후 명세-구현 일치 점검, `FEATURES.md`·`README.md` 릴리스 반영, `front/.md/docs/*` 최종 구현 완료 상태 갱신 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 4절 `완료(Resolved)` 전환을 완료한다.
  - 완료 기준 (DoD):
    - `TASKS_PHASE_08.md` 원문 보관 누락 없음 및 `Recent Completions` 5개 제한 준수 확인
    - `FEATURES.md`·`README.md` 및 `front/.md/docs/*` 4종(실존 파일·링크·UTF-8·CJK) 최종 무결성 검증 완료
  - 작업 상세 결과:
    - **산출물 및 명세-구현 정합성 검수**: `qa/task-p08-qa-01` 리비전(`18b193a`) 기준 `UserController`·`UserService`(`PATCH /api/v1/users/me/password`, `DELETE /api/v1/users/me` 옵션 A Hard Delete + 타인 프로필 `checkedByUser = NULL` 해제 및 소유 데이터 연쇄 삭제, Redis/쿠키 만료), `IntakeLogController`·`IntakeLogService`(`PATCH .../intake-logs/batch-status` 1~30건 원자적 일괄 체크·중복 ID 제거·`alreadyUpdated = true` 멱등 건너뜀 및 `CAREGIVER_TAKEN_ALERT` 비동기 발송), `ErrorCode`(25개 표준 에러 카탈로그)가 `SRS.md` v1.4.0 및 `API_SPEC.md` v1.4.0과 100% 일치함을 확인하고, `.\gradlew.bat test check --no-daemon` 전체 46개 테스트 클래스 / 227개 테스트 케이스 통과를 재확인함.
    - **릴리스·명세·프론트엔드 문서 최종 동기화**:
      - `back/README.md` 5절 로드맵에 Phase 08 완료 항목 추가 및 `back/.md/root/FEATURES.md` 2026-11-19 변경 이력에 `TASK-P08-PM-02` 반영.
      - `back/.md/docs/API_SPEC.md` 및 `front/.md/docs/API_SPEC.md`의 구현 상태 안내를 Phase 01~08 전체 42개 엔드포인트·25개 `ErrorCode` 구현·QA 검증 완료(`46개 클래스 / 227개 테스트`) 상태로 현행화(양방향 참조 치환 3줄 외 100% 일치).
      - `front/.md/docs/FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md` 구현 상태를 Phase 01~08 완료(`42개 API`, `25개 ErrorCode`, `46개 클래스 / 227개 테스트`)로 갱신하고, `BACKEND_RECOMMENDATIONS.md` 4절을 `완료 (Resolved — Phase 08 백엔드 구현 및 E2E QA 검증 완료)`로 전환함.
      - `TASKS_PHASE_08.md` 원문 보관(총 5건) 및 `TASKS.md` `Recent Completions` 5건 제한 준수(`TASK-P07-PM-02` 회전 아웃).
  - 검증 결과:
    - `.\gradlew.bat test check --no-daemon` 및 JUnit XML 집계 결과 전체 46개 테스트 클래스 / 227개 테스트 케이스 통과(통과 227, 실패 0, 오류 0, 건너뜀 0) 확인.
    - 문서 무결성 검증 결과 관련 문서 10종 UTF-8(No BOM)·CJK/치환문자 0건·깨진 링크 0건, 양방향 `API_SPEC.md` 참조 3줄 외 100% 일치, `Recent Completions` 5건·`TASKS_PHASE_08.md` 5건 보관 및 제품 소스 코드 무변경 확인 완료.
