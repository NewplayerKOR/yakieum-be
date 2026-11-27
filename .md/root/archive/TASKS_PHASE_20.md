# TASKS_PHASE_20.md - Phase 20 완료 작업 원문 보관

- **대상 Phase**: Phase 20 (이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 도입 — 무분별한 계정 생성·타인 이메일 선점 방지, Redis 전용 Zero-DB 아키텍처, 기존 Resend SMTP 설정 자동 재사용)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P20-PM-01` Phase 20 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 `SRS.md`/`API_SPEC.md` v2.3.0 개정, Phase 20 WBS 할당 및 프론트엔드 계약 문서 동기화
  - **Phase**: Phase 20
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-27
  - **목표**:
    1. 사용자 승인 설계안(방식 A: 가입 전 6자리 인증코드 OTP 선인증·Redis 전용 Zero-DB, 기가입 이메일 `409 USER_EMAIL_DUPLICATED` 반환 후 프론트엔드 로그인/비밀번호 찾기 유도, 기존 Resend SMTP 환경변수 자동 폴백 재사용)을 `SRS.md` v2.3.0(`5.20`절) 및 `API_SPEC.md` v2.3.0(`4.1.1`·`4.1.2`절, `SignupRequest.emailVerificationToken`, 신규 `ErrorCode` 4종, 합계 72개 API·39개 `ErrorCode`)에 확정 반영한다.
    2. `origin/main`(`db7b409`, Phase 19 Cloud Run SMTP 바인딩 핫픽스 완료)과 작업 ID 충돌을 피하기 위해 본 기능을 **Phase 20**으로 배정하고, `TASKS.md` Backlog에 실행 WBS 3건(`TASK-P20-DEV-01`, `TASK-P20-QA-01`, `TASK-P20-PM-02`)을 등록한다.
    3. `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 3종을 v2.3.0 계약 및 `409` → 로그인/비밀번호 찾기 유도 UX 가이드로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v2.3.0(`5.20`절) 및 `API_SPEC.md` v2.3.0(72개 API·39개 `ErrorCode`)에 6자리 OTP 선인증, 60초 쿨다운·일 10회·5회 시도 제한, 1회용 `emailVerificationToken` 바인딩 및 Phase 19 `EnvProdExampleBindingConsistencyTest` 정합성 요구사항이 명시된다.
    - `TASKS.md` Backlog에 Phase 20 DEV/QA/PM 작업 3건이 등록되고 `Recent Completions` 최대 5건 규칙 및 `TASKS_PHASE_20.md` 보관 링크가 유지된다.
    - `front/.md/docs/*` 3종이 v2.3.0으로 동기화되고 모든 수정 문서가 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `SRS.md` v2.3.0(`5.20`절 신설), `API_SPEC.md` v2.3.0(`1.3`·`2`·`4.1`·`4.1.1`·`4.1.2`절 개정, 72개 API·39개 `ErrorCode`), `README.md`(Phase 19 완료·Phase 20 명세 확정 반영), `FEATURES.md`(Changelog 기록), `TASKS.md`(Phase 20 WBS 3건 등록·최근 완료 5건 유지·Phase 20 보관 링크 연결), `archive/TASKS_PHASE_20.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정·신설 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄(`API_SPEC_DIFF_LINES=6`) 외 100% 일치·`TASKS.md` `OPEN_BACKLOG=3`/`RECENT=5`·`src/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (코드 구현 및 테스트·실기동 스모크 검증은 후속 `TASK-P20-DEV-01` 및 `TASK-P20-QA-01`에서 수행).
