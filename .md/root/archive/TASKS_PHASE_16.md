# TASKS_PHASE_16.md - Phase 16 완료 작업 원문 보관

- **대상 Phase**: Phase 16 (`약이음 (yakieum)` Tier 3 전면 리브랜딩 — Java 패키지 `com.yakieum` 346개 파일 이전, 설정·Docker·메트릭·대외 문자열 및 문서 v2.0.0 일괄 전환)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P16-PM-01` Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 `SRS.md`/`API_SPEC.md` v2.0.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 16
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-25
  - **목표**:
    1. `main`을 `origin/main`(`b2f00dc`, Phase 14~15 반영 완료)으로 최신 동기화한다.
    2. 확정된 신규 브랜드 **`약이음 (yakieum)`** Tier 3 전면 리브랜딩 매핑 기준(`com.yakieum`, `YakieumBackApplication`, `yakieum-back`, `yakieum.*`, Docker/DB `yakieum`, 초대코드 `YI-XXXX-XXXX`, 내보내기 파일명 `yakieum-intake-...`, 메일·OAuth2 기본 닉네임)을 `SRS.md` v2.0.0(`5.17`절) 및 `API_SPEC.md` v2.0.0에 확정 반영한다.
    3. `TASKS.md` Backlog에 Phase 16 실행 WBS 4건(`TASK-P16-DEV-01`, `TASK-P16-DEV-02`, `TASK-P16-QA-01`, `TASK-P16-PM-02`)을 등록하고 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 3종을 v2.0.0 사전 계약 상태로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v2.0.0(`5.17`절) 및 `API_SPEC.md` v2.0.0(64개 API·33개 `ErrorCode` 유지)에 `약이음 (yakieum)` Tier 3 리브랜딩 계약과 과거 아카이브 보존 원칙이 명시된다.
    - `TASKS.md` Backlog에 Phase 16 DEV/QA/PM 작업 4건이 등록되고 `Recent Completions` 최대 5건 규칙 및 `TASKS_PHASE_16.md` 보관 링크가 유지된다.
    - `front/.md/docs/*` 3종이 v2.0.0과 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `main`을 `origin/main`(`b2f00dc`)으로 최신 동기화 완료.
    - `SRS.md` v2.0.0, `API_SPEC.md` v2.0.0, `README.md`, `TASKS.md`, `archive/TASKS_PHASE_16.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 개정·동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정 문서 8종 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=4`·`src/main/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (구현·검증은 `TASK-P16-DEV-01`~`DEV-02` 및 `TASK-P16-QA-01`에서 수행).
