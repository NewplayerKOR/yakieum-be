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
