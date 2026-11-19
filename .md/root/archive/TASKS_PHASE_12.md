# TASKS_PHASE_12.md - Phase 12 완료 작업 원문 보관

- **대상 Phase**: Phase 12 (외부 연동 & 계정 복구 확장: F9 식약처 낱알 식별 검색, F11 이메일 비밀번호 찾기·재설정, F5 처방전·약봉투 OCR 초안 생성)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P12-PM-01` Phase 12(`F9` 낱알식별 · `F11` 이메일 비밀번호 찾기/재설정 · `F5` 처방전 OCR 초안) `SRS.md`/`API_SPEC.md` v1.8.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 12
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-19
  - **목표**:
    1. Phase 11 최종 검수본(`TASK-P11-PM-02`)을 `main`/`origin/main`(`da1ad64`)에 최신 동기화한다.
    2. 마스터 로드맵 최종 단계인 Phase 12(`F9` 식약처 낱알 식별 검색, `F11` 이메일 비밀번호 찾기·재설정, `F5` 처방전·약봉투 OCR 초안 생성 — DB 스키마 무변경, `Mock`/Real 어댑터 분리)의 도메인 규칙 및 REST API 계약을 `SRS.md` v1.8.0 및 `API_SPEC.md` v1.8.0(64개 엔드포인트, 33개 표준 `ErrorCode`)에 확정 반영한다.
    3. `TASKS.md`에 Phase 12 실행 WBS 5건(`TASK-P12-DEV-01`~`DEV-03`, `TASK-P12-QA-01`, `TASK-P12-PM-02`)을 등록하고 `front/.md/docs/*` 전달 문서 3종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`)을 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v1.8.0(`5.14`절) 및 `API_SPEC.md` v1.8.0(`14.1`~`14.4`절, 총 64개 API·33개 `ErrorCode`)에 Phase 12 4개 엔드포인트 계약, `Mock`/Real 어댑터 분리, 계정 열거 방지, 개인정보 메모리 무저장 원칙이 명시된다.
    - `TASKS.md` Backlog에 Phase 12 DEV/QA/PM 작업 5건이 등록되고 `Recent Completions` 최대 5건 규칙이 유지된다.
    - `front/.md/docs/*` 3종이 최신 계약과 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `back` `main`/`origin/main`을 `da1ad64`로 최신 동기화 완료.
    - `SRS.md` v1.8.0, `API_SPEC.md` v1.8.0, `README.md`, `TASKS.md`, `archive/TASKS_PHASE_12.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 개정·동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정 문서 전체 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=5`·제품 소스 코드 무변경 확인.
  - **미실행 사항**: 없음 (구현·검증은 `TASK-P12-DEV-01`~`DEV-03` 및 `TASK-P12-QA-01`에서 수행).
