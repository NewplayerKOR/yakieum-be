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
