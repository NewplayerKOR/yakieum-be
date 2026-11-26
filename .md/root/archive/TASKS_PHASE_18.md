# TASKS_PHASE_18.md - Phase 18 완료 작업 원문 보관

- **대상 Phase**: Phase 18 (운영 Mail Sender 하드닝 — SMTP 타임아웃·HTML/Text 멀티파트·Resend 기준 가이드 및 Cloudflare R2 프로필 이미지 업로드 — Flyway `V6`·AWS SDK v2 R2 어댑터·EXIF 제거·`AFTER_COMMIT` 정리)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P18-PM-01` Phase 18 운영 Mail Sender 하드닝 및 Cloudflare R2 프로필 이미지 업로드 `SRS.md`/`API_SPEC.md` v2.2.0 개정, Phase 18 WBS 할당 및 프론트엔드 계약 문서 동기화
  - **Phase**: Phase 18
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-26
  - **목표**:
    1. 사용자 승인 계획(Phase 18/20 독립 분리, Resend SMTP 기준 + Brevo/Gmail 호환, Cloudflare R2 `https://media.ttagyulab.com` 커스텀 도메인)에 따라 `SRS.md` v2.2.0(`5.19`절·ERD `PROFILES` 이미지 컬럼) 및 `API_SPEC.md` v2.2.0(`5.7`절 `POST`/`DELETE /api/v1/profiles/{profileId}/image`, `profileImageUrl` DTO 전파, 신규 `ErrorCode` 2종 `PROFILE_IMAGE_INVALID`·`STORAGE_UPLOAD_FAILED`, 합계 70개 API·35개 `ErrorCode`)을 확정 개정한다.
    2. `TASKS.md` Backlog에 Phase 18 실행 WBS 4건(`TASK-P18-DEV-01`, `TASK-P18-DEV-02`, `TASK-P18-QA-01`, `TASK-P18-PM-02`)을 추가 등록하고 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`를 v2.2.0으로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v2.2.0(`5.19`절) 및 `API_SPEC.md` v2.2.0(70개 API·35개 `ErrorCode`)에 Mail Sender 하드닝 및 Cloudflare R2 프로필 이미지 계약이 반영된다.
    - `TASKS.md` Backlog에 기존 Phase 17 4건을 보존하면서 Phase 18 4건이 추가 등록(`OPEN_BACKLOG=8`)되고, `Recent Completions` 최대 5건 및 `TASKS_PHASE_18.md` 보관 링크가 유지된다.
    - `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`가 v2.2.0으로 동기화되고 모든 수정 문서가 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `SRS.md` v2.2.0(`5.19`절 및 ERD `PROFILES` 컬럼 반영), `API_SPEC.md` v2.2.0(`5.7`절, 70개 엔드포인트·35개 `ErrorCode`), `TASKS.md`(Phase 18 WBS 4건 추가·최근 완료 5건 유지·Phase 18 아카이브 연결), `archive/TASKS_PHASE_18.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md` 동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정·신설 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=8`·`src/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (구현·테스트·실기동 검증은 `TASK-P18-DEV-01`~`DEV-02` 및 `TASK-P18-QA-01`에서 수행).
