# TASKS_PHASE_09.md - Phase 09 완료 작업 원문 보관

- **대상 Phase**: Phase 09 (가족 돌봄·알림 인프라 고도화 & 통합 대시보드: F6 인앱 알림 이력함, F7 가족 전체 오늘 대시보드, F8 방해 금지 시간·알림 세부 설정)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P09-PM-01` Phase 09~12 확장 마스터 로드맵 확정, Phase 09 `SRS.md`/`API_SPEC.md` v1.5.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 09
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**:
    1. F1~F12 전체 확장 기능을 의존성·외부 연동 여부에 따라 4개 Phase(`Phase 09: F6·F7·F8`, `Phase 10: F1·F2·F3`, `Phase 11: F4·F10·F12`, `Phase 12: F9·F11·F5`)로 분할한 마스터 로드맵을 확정하고 `README.md`에 반영한다.
    2. Phase 09(`F6` 인앱 알림 이력함, `F7` 가족 전체 오늘 복약 대시보드, `F8` 방해 금지 시간 및 알림 세부 수신 설정)의 데이터 모델·비즈니스 규칙·REST API 계약을 `SRS.md` v1.5.0 및 `API_SPEC.md` v1.5.0(48개 엔드포인트, 26개 표준 `ErrorCode`)에 확정 반영한다.
    3. `TASKS.md`에 Phase 09 실행 WBS(`TASK-P09-DEV-01`, `TASK-P09-DEV-02`, `TASK-P09-QA-01`, `TASK-P09-PM-02`)를 등록하고 `front/.md/docs/*` 전달 문서 3종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`)을 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v1.5.0에 `User` 방해 금지/세부 수신 설정(`@ColumnDefault` `ddl-auto: update` 호환), `NotificationLog` 엔티티·방해 금지 기록 보존 정책·30일 정리 스케줄러·회원탈퇴 FK 정리 연동 및 `GET /api/v1/dashboard/today` 집계 규칙(`5.11`절)이 명시된다.
    - `API_SPEC.md` v1.5.0에 신규 6개 엔드포인트(`10.5`~`10.9`, `11.1`) 및 신규 에러 코드 `NOTIFICATION_NOT_FOUND`(총 48개 API, 26개 `ErrorCode`)가 반영된다.
    - `TASKS.md` Backlog에 Phase 09 DEV/QA/PM 작업 4건이 등록되고 `Recent Completions` 최대 5건 규칙이 유지된다.
    - `front/.md/docs/*` 3종이 최신 계약과 동기화되고, 모든 문서가 UTF-8(No BOM)·CJK/치환문자 0건·링크 정합성 기준을 통과한다.
  - **실제 결과**:
    - `back/.md/docs/SRS.md` v1.5.0 개정(ERD 및 `5.11`절 추가), `back/.md/docs/API_SPEC.md` v1.5.0 개정(48개 엔드포인트, 26개 `ErrorCode`), `back/README.md` Phase 09~12 로드맵 반영 완료.
    - `back/.md/root/TASKS.md` Phase 09 WBS 4건 등록, `archive/TASKS_PHASE_09.md` 원문 보관 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 동기화 완료.
  - **검증 범위 및 증거**:
    - PowerShell 자동 검증으로 수정 문서 전체 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `Recent Completions = 5`·제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음 (Phase 09 구현·테스트는 `TASK-P09-DEV-01`~`DEV-02` 및 `TASK-P09-QA-01`에서 수행).
