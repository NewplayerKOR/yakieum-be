# TASKS_PHASE_17.md - Phase 17 완료 작업 원문 보관

- **대상 Phase**: Phase 17 (서버리스 알림 파이프라인 정상화 — GCP Cloud Scheduler 무료 3 Job 트리거, Upstash Redis Smart Gate, Cloud Run 응답 전 완료 대기, Web Push `Encoding.AES128GCM`·`Urgency: HIGH` 표준화 및 테스트 알림 진단 API)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P17-PM-01` Phase 17 서버리스 알림 파이프라인 정상화 `SRS.md`/`API_SPEC.md` v2.1.0 개정, Phase 17 WBS 할당 및 프론트엔드 계약 문서 동기화
  - **Phase**: Phase 17
  - **담당**: PM
  - **우선순위**: P0
  - **완료일**: 2026-11-26
  - **목표**:
    1. 운영 실측 진단 결과(프론트엔드 VAPID·`fcm.googleapis.com` 구독 정상이나 운영 `SCHEDULING_ENABLED=false`·Cloud Run `min-instances=0`/CPU Throttling으로 `reminder_sent=false`, `notification_logs=0건`, `WebPushEventListener` 비동기 미대기, `VapidWebPushSender` 구형 `Encoding.AESGCM` 기본값, `alarmEnabled` 미필터)를 반영해 서버리스 월 $0 알림 아키텍처 요구사항을 `SRS.md` v2.1.0(`5.18`절)에 확정한다.
    2. `API_SPEC.md` v2.1.0에 신규 4개 엔드포인트(`POST /api/v1/notifications/test`, `POST /api/internal/scheduler/{tick,daily-maintenance,low-stock}`, 합계 68개) 및 Rate Limit·`X-Scheduler-Secret` Fail-Closed 인증 계약을 추가한다.
    3. `TASKS.md` Backlog에 Phase 17 실행 WBS 4건(`TASK-P17-DEV-01`, `TASK-P17-DEV-02`, `TASK-P17-QA-01`, `TASK-P17-PM-02`)을 등록하고 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`를 v2.1.0 계약 기준으로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v2.1.0(`5.18`절) 및 `API_SPEC.md` v2.1.0(68개 API·33개 `ErrorCode` 유지)에 서버리스 트리거·Redis Smart Gate·`AES128GCM`·응답 전 대기·테스트 알림 계약이 반영된다.
    - `TASKS.md` Backlog에 Phase 17 DEV/QA/PM 작업 4건이 등록되고 `Recent Completions` 최대 5건 규칙 및 `TASKS_PHASE_17.md` 보관 링크가 유지된다.
    - `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md`가 v2.1.0으로 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `SRS.md` v2.1.0(`5.18`절 신설), `API_SPEC.md` v2.1.0(`10.10`절 및 `15`절 3종 신설, 68개 엔드포인트), `TASKS.md`(Phase 17 WBS 4건 할당·최근 완료 5건 유지·Phase 17 아카이브 연결), `archive/TASKS_PHASE_17.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF}.md` 동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 백엔드·프론트엔드 수정 문서 전체 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=4`·`src/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (코드 구현 및 테스트·실서버 검증은 `TASK-P17-DEV-01`~`DEV-02` 및 `TASK-P17-QA-01`에서 수행).
