# TASKS.md - Single Source of Tasks

[작성 및 수정 규칙]

- **상태 표기 및 위치**: `[ ]` 대기(`Backlog`) | `[-]` 진행 중(`Active Tasks`) | `[x]` 완료(보관 후 `Recent Completions` 요약) | `[!]` 블로커/이슈(`Active Tasks` 유지). 모든 역할은 착수 시 `Backlog`에서 `Active Tasks`로 이동하고, 상태 변경과 블로커 판단은 `AGENTS.md`의 공통 기준을 따른다.
- **우선순위**: `P0` (긴급) > `P1` (중요) > `P2` (개선/선택). 결함의 영향과 긴급도는 `AGENTS.md`의 분류 기준으로 판단한다.
- **업무 식별**: 작업마다 프로젝트 전역 고유 작업 ID(`T-001` 등)·`Phase`·`우선순위`·`담당`·`선행 조건`·`목표`·`완료 기준(DoD)`을 명시한다. 첫 Phase는 `01`이며 이후 PM이 증가시키고, 작업 ID는 보관 후에도 변경하거나 재사용하지 않는다. *(Phase 01~22 기존 보관 이력 ID인 `TASK-P01`~`P22-*`는 원형 보존하며, Phase 23 신규 작업부터 `T-001` 순번을 적용한다.)*
- **수정 권한 및 트랙**: PM·DEV·QA_DEVOPS 모든 역할이 본인 작업 결과를 기록하기 위해 이 파일을 수정할 수 있다(경량 직접 수정 트랙에서는 작업자가 직접 작업 ID를 부여해 기록·보관한다). 단, 다른 역할의 미완료 작업을 임의로 삭제하거나 완료 처리하지 않는다. 오타·`README.md` 소폭 보완 같은 초경량 순수 문서 수정은 `AGENTS.md` 3.1 예외 기준에 따라 등록·보관을 생략할 수 있다.
- **검증 및 완료**: `AGENTS.md` 1.4의 작업 유형별 검증 기준과 필수 검증 기록 6요소를 충족한 뒤 `[x]`로 변경한다.
- **활성 작업 단일화 및 병렬 안전**: 진행·대기·블로커 업무는 본 파일에서만 관리한다. 수정 직전 최신 내용을 다시 읽고 본인 작업 블록만 최소 범위로 편집하며, 세션 중단 시 `[-]` 항목에 재개 체크포인트를 남긴다.
- **최근 완료 요약 및 보관**: 완료 작성자가 `archive/TASKS_PHASE_n.md` 원문 보관과 링크 확인을 마친 뒤 아래 `Recent Completions` 요약으로 교체한다(보관 실패 시 원문 선삭제 금지). 요약은 `작업 ID · 제목 · 완료 시각(YYYY-MM-DD HH:MM) · 핵심 결과 · 검증 범위 · 후속 인계 · 원문 링크`를 완료 시각 내림차순으로 최대 5개 유지한다. 초과 요약을 제거해도 보관 원문은 유지한다.
- **보관 위치 및 초기 상태**: 본 파일과 같은 디렉터리의 `archive/TASKS_PHASE_01.md` 등 해당 Phase 파일에 원문을 보관하고 아래 `Phase Archives`에 연결한다. 실제 완료 작업이 없으면 빈 보관 파일이나 링크를 미리 만들지 않는다.
- **문서 구분**: `FEATURES.md`에는 구현·검증된 사용자 기능의 현재 명세를 반영하고, 작업 원문과 상세 이력은 Phase별 보관 파일에 유지한다.

---

## 1. Active Tasks (진행 중 [-] / 블로커 [!])

(현재 진행 중이거나 블로커 상태인 작업 없음)

---

## 2. Backlog (대기 중인 작업)

### [PM]

(대기 중인 작업 없음)

### [DEV]

(대기 중인 작업 없음)

### [QA / DevOps]

(대기 중인 작업 없음)

---

## 3. Recent Completions (최근 완료 요약)

- [x] **[T-002]** 전체 소스코드 한국어 주석 작성 및 기존 주석 동기화 (`2026-12-17 23:36`) — `src/main/java` 전체 295파일·설정/인프라 8파일·핵심 통합 테스트 16파일(총 319파일)에 `AGENTS.md` 1.9 기준 평서형 주석 작성 및 구식 주석 동기화(Flyway `V1`~`V6` 무변경, Java 311파일 실행 토큰 차이 `0건`, 내부 `//` 주석 `23→514줄`) | 검증 범위: `DEV 자체 검증 (로컬, 103클래스/467테스트, Checkstyle 0, JaCoCo Line 91.53%)` | 후속 인계: `QA 독립 검증: 아니오`, `FEATURES 갱신 해당 없음` | [원문](archive/TASKS_PHASE_23.md#t-002-전체-소스코드-한국어-주석-작성-및-기존-주석-동기화)
- [x] **[T-001]** 거버넌스 및 역할 문서 체계 갱신 (`2026-12-17 19:26`) — 최상위 루트 `AGENTS.md`(4절 완결)·`CLAUDE.md` 단일 정본 배치 및 중복 `.md/root/AGENTS.md` 제거, `.md/roles/` 3종 갱신, `FEATURES.md` 7열·2절 전환(27개 기능·Changelog 보존) 및 `TASKS.md` 신규 규칙·5절 템플릿 이관 | 검증 범위: `PM 자체 문서 검증 (로컬, 순수 문서)` | 후속 인계: `QA 독립 검증: 아니오`, `FEATURES 갱신 완료` | [원문](archive/TASKS_PHASE_23.md#t-001-거버넌스-및-역할-문서-체계-갱신)
- [x] **[TASK-P22-QA-01]** 운영 Neon PostgreSQL 80.2 CU-hours 과다 소진 원인 실측 규명, Secret Manager 긴급 복구(`SCHEDULING_ENABLED=false`) 및 `prod` 프로파일 서버리스 절전 Fail-Safe 하드닝 (`2026-12-13`) — Secret Manager `v9`(`SCHEDULING_ENABLED=false`, `DB_POOL_IDLE_TIMEOUT_MS=30000`) 즉시 복구 및 `application.yaml` `prod` Fail-Safe·회귀 테스트·배포 가이드 반영, Cloud Run `yakieum-back-00019-q2h` 배포 후 `/tick` `200 OK`·`[scheduling-*]` `0건` 실증 | 검증 범위: `독립 QA · 운영 수락 (103클래스/467테스트, Checkstyle 0, JaCoCo Line 91.53%)` | 후속 인계: `QA 독립 검증: 완료`, `FEATURES 갱신 해당 없음` | [원문](archive/TASKS_PHASE_22.md)
- [x] **[TASK-P21-QA-02]** Phase 21 개선 후 After 정량 재측정, 전체 회귀 검증 및 포트폴리오 벤치마크 리포트·`README.md` 요약 반영 (`2026-12-04`) — `DEV-01`~`DEV-04` After 실측 완료(식약처 256/256페이지 25,517건 `13.14초`, `SELECT count(*)` 0회·`p95 -49.4%`, 동시 체크 5/5라운드 정합성 100%, `pool=5` 10스레드 `30,076.52ms → 73.63ms` 408.5×) 및 `.md/docs/PERFORMANCE_BENCHMARK.md`·`README.md` 반영 | 검증 범위: `독립 QA (로컬, 103클래스/466테스트, Checkstyle 0, JaCoCo Line 91.55%)` | 후속 인계: `QA 독립 검증: 완료`, `FEATURES 갱신 해당 없음` | [원문](archive/TASKS_PHASE_21.md)
- [x] **[TASK-P21-DEV-04]** `MfdsPillIdentificationClient` Base64 `serviceKey` URL 인코딩(`+`/`/`/`=`) 누락 수정 및 타 식약처 클라이언트 점검 (`2026-12-04`) — `MfdsResponseSupport.normalizeServiceKey()` `UriUtils.decode` 전환 및 URI 템플릿 변수 확장 적용으로 1회 퍼센트 인코딩 보장, 타 식약처 클라이언트 3종 회귀 테스트 보강 | 검증 범위: `DEV 자체 검증 (로컬, 103클래스/466테스트, Checkstyle 0, JaCoCo Line 91.55%)` | 후속 인계: `QA 완료(TASK-P21-QA-02)`, `FEATURES 갱신 해당 없음` | [원문](archive/TASKS_PHASE_21.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
- [Phase 03 완료 보관 기록 (TASKS_PHASE_03.md)](archive/TASKS_PHASE_03.md)
- [Phase 04 완료 보관 기록 (TASKS_PHASE_04.md)](archive/TASKS_PHASE_04.md)
- [Phase 05 완료 보관 기록 (TASKS_PHASE_05.md)](archive/TASKS_PHASE_05.md)
- [Phase 06 완료 보관 기록 (TASKS_PHASE_06.md)](archive/TASKS_PHASE_06.md)
- [Phase 07 완료 보관 기록 (TASKS_PHASE_07.md)](archive/TASKS_PHASE_07.md)
- [Phase 08 완료 보관 기록 (TASKS_PHASE_08.md)](archive/TASKS_PHASE_08.md)
- [Phase 09 완료 보관 기록 (TASKS_PHASE_09.md)](archive/TASKS_PHASE_09.md)
- [Phase 10 완료 보관 기록 (TASKS_PHASE_10.md)](archive/TASKS_PHASE_10.md)
- [Phase 11 완료 보관 기록 (TASKS_PHASE_11.md)](archive/TASKS_PHASE_11.md)
- [Phase 12 완료 보관 기록 (TASKS_PHASE_12.md)](archive/TASKS_PHASE_12.md)
- [Phase 13 완료 보관 기록 (TASKS_PHASE_13.md)](archive/TASKS_PHASE_13.md)
- [Phase 14 완료 보관 기록 (TASKS_PHASE_14.md)](archive/TASKS_PHASE_14.md)
- [Phase 15 완료 보관 기록 (TASKS_PHASE_15.md)](archive/TASKS_PHASE_15.md)
- [Phase 16 완료 보관 기록 (TASKS_PHASE_16.md)](archive/TASKS_PHASE_16.md)
- [Phase 17 완료 보관 기록 (TASKS_PHASE_17.md)](archive/TASKS_PHASE_17.md)
- [Phase 18 완료 보관 기록 (TASKS_PHASE_18.md)](archive/TASKS_PHASE_18.md)
- [Phase 19 완료 보관 기록 (TASKS_PHASE_19.md)](archive/TASKS_PHASE_19.md)
- [Phase 20 완료 보관 기록 (TASKS_PHASE_20.md)](archive/TASKS_PHASE_20.md)
- [Phase 21 완료 보관 기록 (TASKS_PHASE_21.md)](archive/TASKS_PHASE_21.md)
- [Phase 22 완료 보관 기록 (TASKS_PHASE_22.md)](archive/TASKS_PHASE_22.md)
- [Phase 23 완료 보관 기록 (TASKS_PHASE_23.md)](archive/TASKS_PHASE_23.md)

---

## 5. Templates (표준 작성 템플릿 — 참조 전용)

> 아래 코드 블록은 신규 항목 작성 시 복사해 사용하는 서식 예시다. 실제 활성 작업으로 취급하지 않는다.

### 5.1 작업 항목 (`Active Tasks` / `Backlog`)
```markdown
- [ ] **[T-001]** 작업 제목 (`Phase 23` | `P1` | `담당: DEV` | `트랙: 표준/경량` | `선행: 없음`)
  - **목표**: ...
  - **완료 기준 (DoD)**:
    - ...
  - **후속 인계 필요**: `QA 독립 검증: 예/아니오` | `FEATURES.md 갱신: 예/아니오`
  - **진행/중단 메모** (`[-]` 진행 중 필요 시): 현재 진행 위치 / 수정 파일 / 다음 재개 지점
  - **블로커 정보** (`[!]` 전환 시 필수): 원인 / 다음 담당 / 해제 조건
```

### 5.2 결함 등록 (`QA → DEV`, `Backlog [DEV]`에 등록)
```markdown
- [ ] **[T-002]** [BUG] 결함 요약 (`Phase 23` | `P1` | `담당: DEV` | `관련: T-001` | `선행: 없음`)
  - **재현 조건**: ...
  - **기대 결과**: ...
  - **실제 결과**: ...
  - **영향 및 우선순위 근거**: ...
  - **완료 기준 (DoD)**:
    - 수정 전 동일 조건 재현 확인
    - 수정 후 동일 조건 회귀 테스트 통과 및 관련 단위 테스트 추가
  - **후속 인계 필요**: `QA 독립 검증: 예` | `FEATURES.md 갱신: 예/아니오`
```

### 5.3 최근 완료 요약 (`Recent Completions`, 최대 5개, 완료 시각 내림차순)
```markdown
- [x] **[T-001]** 작업 제목 (`2026-12-17 14:30`) — 핵심 결과 1줄 | 검증 범위: `DEV 자체 검증 (로컬)` | 후속 인계: `QA 대기(T-003)`, `FEATURES 갱신 완료/필요` | [원문](archive/TASKS_PHASE_23.md#t-001-작업-제목)
```

### 5.4 완료 원문 보관 및 정정 이력 (`archive/TASKS_PHASE_23.md`)
```markdown
## [T-001] 작업 제목

- **상태**: `[x]` 완료 (`2026-12-17 14:30`)
- **메타데이터**: `Phase 23` | `P1` | `담당: DEV` | `트랙: 표준/경량` | `선행: 없음`
- **목표**: ...
- **완료 기준 (DoD)**:
  - [x] ...
- **진행 결과**: ...
- **실패 / 판단 이력**:
  - 주요 가정, 시도한 대안, 시행착오 및 의사결정 근거
- **검증 기록 (필수 6요소)**:
  - **실행 명령 / 확인 방법**: ...
  - **대상 리비전 / 검토 시점**: `git commit hash` 또는 `YYYY-MM-DD HH:MM`
  - **실제 결과**: 통과 N / 실패 N / 건너뜀 N (중복 실행 여부 명시)
  - **검증 범위**: `DEV 자체 검증` / `독립 QA` / `배포·운영 수락` (`로컬` / `모의 응답` / `실제 외부 연동` / `운영`)
  - **증거 경로 / 출처**: 프로젝트 루트 기준 파일 경로 또는 로그/링크
  - **미실행 사항과 제한**: ...
- **후속 인계**: `QA 독립 검증: 예/아니오 (관련 ID)` | `FEATURES.md 갱신: 완료/필요/해당 없음` | `.env.example`·의존성 변경 여부
- **정정 이력** (보관 후 수정 시에만 기존 내용 보존 후 추가):
  - `YYYY-MM-DD`: 정정 사유 및 내용
```
