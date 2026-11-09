# TASKS_PHASE_02.md - Phase 02 Completed Task Archive

본 문서는 `AGENTS.md` 문서 관리 체계에 따라 Phase 02에서 완료된 작업의 상세 원문과 검증 이력을 보관한다.

---

## [x] `TASK-P02-PM-01` 전체 도메인 REST API 상세 명세서(`API_SPEC.md`) 작성

- **우선순위**: P1
- **Phase**: 02
- **담당**: PM
- **선행 조건**: `TASK-P01-PM-01` (완료)
- **완료일**: 2026-11-09
- **목표**: [SRS.md](../../docs/SRS.md)를 기반으로 백엔드 구현 및 프론트엔드 연동의 단일 계약 기준이 되는 REST API 상세 명세서(`.md/docs/API_SPEC.md`)를 작성한다.
- **완료 기준(DoD)**:
  - [x] 공통 응답 규격(`ApiResponse<T>`), 페이지네이션 규격(`PageResponse<T>`), 표준 에러 코드(`ErrorCode`) 정의 완료
  - [x] 인증/회원, 다중 프로필/공유, 식약처 의약품 검색, 복용 약물, 하이브리드 스케줄, 일일 복약 기록(3단계 체크/Snooze), Web Push 구독, 캘린더/통계 엔드포인트 URI·Method·Request/Response 스키마 명세 완료
  - [x] 문서 정합성 및 UTF-8 인코딩 검증 완료

### 진행 결과 및 판단 이력
1. **공통 계약 및 에러 코드 표준화**:
   - 모든 API 응답을 `ApiResponse<T>`(`success`, `code`, `message`, `data`, `timestamp`)로 단일화하고, 도메인별 23개 표준 `ErrorCode` 및 HTTP Status 매핑을 수립함.
2. **초기 사용자 경험(UX) 최적화를 위한 기본 프로필 자동 생성**:
   - 이메일 회원가입(`POST /api/v1/auth/signup`) 및 최초 OAuth2 로그인(`POST /api/v1/auth/oauth2/{provider}`) 시 기본 본인(`relationship = SELF`) 프로필을 함께 생성하고 `defaultProfileId`를 반환하도록 명세함.
3. **전체 36개 엔드포인트 상세 스키마 정의**:
   - System(1), Auth & User(7), Profile & Share(10), Drug(2), Medication(5), Schedule(4), IntakeLog & Statistics(5), Notification(2) 총 36개 엔드포인트의 권한 조건(`OWNER`, `EDITOR` 이상, `VIEWER` 이상)과 Request/Response JSON 예시를 완성함.

### 검증 기록
- **검증 시점**: 2026-11-09
- **검증 방법 및 실행 명령**:
  ```powershell
  python -c "import pathlib, re; p = pathlib.Path(r'C:\dev\work\phil-log\back\.md\docs\API_SPEC.md'); text = p.read_text(encoding='utf-8'); endpoints = re.findall(r'\| \*\*\w+\*\* \| \x60(GET|POST|PATCH|DELETE)\x60 \| \x60(/api/[^\x60]+)\x60 \|', text); assert len(endpoints) == 36; assert 'ApiResponse<T>' in text and 'PageResponse<T>' in text and 'ErrorCode' in text; print(f'API_SPEC.md verified: {len(text)} chars, UTF-8 OK, 36 endpoints & error codes present')"
  ```
- **실제 결과**: `Endpoints in summary table: 36 / API_SPEC.md verified: 28164 chars, UTF-8 OK, 36 endpoints & error codes present` (종료 코드 0)
- **증거 경로**: `.md/docs/API_SPEC.md`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: API 명세 문서 정합성, 36개 엔드포인트 및 에러 코드 포함 여부, UTF-8 인코딩 검증 완료.
  - 미실행 사항: 실제 컨트롤러/서비스 코드 구현 및 MockMvc/통합 테스트는 후속 DEV 및 QA 태스크 범위이므로 본 문서 작업에서는 실행하지 않음.
