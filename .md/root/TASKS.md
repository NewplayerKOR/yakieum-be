# TASKS.md - Single Source of Tasks

[작성 및 수정 규칙]

- 상태 표기: [ ] 대기 | [-] 진행 중 | [x] 완료 | [!] 블로커/이슈. 상태 변경과 블로커 판단은 AGENTS.md의 공통 기준을 따른다.
- 우선순위: P0 (긴급) > P1 (중요) > P2 (개선/선택). 결함의 영향과 긴급도는 AGENTS.md의 분류 기준으로 판단한다.
- 업무 식별: 작업마다 프로젝트 내 고유 작업 ID·Phase·담당·목표·완료 기준(DoD)을 명시한다. 첫 Phase는 01이며 이후 증가시키고, 작업 ID는 보관 후에도 재사용하지 않는다.
- 검증 및 완료: AGENTS.md의 작업 유형별 검증 기준을 적용하고, DoD·실제 결과·검증 범위·증거·미실행 사항을 확인한 뒤 [x]로 변경한다. 다른 역할의 미완료 작업을 임의로 완료 처리하지 않는다.
- 활성 작업 단일화: 진행·대기·보류 업무는 본 파일에서만 관리한다. 완료 원문 보관과 정정 절차는 AGENTS.md의 작업 라이프사이클을 따른다.
- 최근 완료 요약: 완료 작성자가 원문 보관과 링크 확인을 마친 뒤 요약으로 전환한다. 작업 ID·제목·완료일·핵심 결과·검증 범위·원문 링크를 완료 시각 내림차순으로 최대 5개 유지한다. 초과 요약을 제거해도 보관 원문은 유지한다.
- 보관 위치: 본 파일과 같은 디렉터리의 archive/TASKS_PHASE_01.md 등 해당 Phase 파일에 원문을 보관하고 아래 Phase별 보관 목록에 연결한다. 실제 완료 작업이 없으면 빈 보관 파일이나 링크를 미리 만들지 않는다.
- 문서 구분: FEATURES.md에는 구현·검증된 사용자 기능의 현재 명세를 반영하고, 작업 원문과 상세 이력은 Phase별 보관 파일에 유지한다.

---

## 1. Active Tasks (진행 중인 작업)

(현재 진행 중인 작업 없음)

---

## 2. Backlog (대기 중인 작업)

### [DEV]

(현재 대기 중인 DEV 작업 없음)

### [QA / DevOps]

(현재 대기 중인 QA / DevOps 작업 없음)

### [PM]

(현재 대기 중인 PM 작업 없음)

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P13-PM-02` Phase 13 최종 검수, `BACKEND_RECOMMENDATIONS.md` 6~7절 완료 전환 및 릴리스·프론트엔드 문서 최종 동기화 (완료일: 2026-11-20)
  - 핵심 결과: Phase 13 `AdministrationRoute` 6종·`DosageUnit` 10종·Flyway `V4`·OCR 3단계 폴백 매칭 구현과 `SRS.md`/`API_SPEC.md` v1.9.0 정합성을 최종 검수하고, `API_SPEC.md`·`README.md`·`FEATURES.md`·`TASKS.md`·`archive/TASKS_PHASE_13.md` 및 `front/.md/docs/*` 4종(`BACKEND_RECOMMENDATIONS.md` 6~7절 `완료(Resolved)` 전환 포함)을 Phase 01~13 전체 구현·검증 완료 상태로 최종 동기화함.
  - 검증 범위: `.\gradlew.bat check --no-daemon` 재실행(`80개 클래스 / 352개 테스트 통과`, Checkstyle 0건), 수정 문서 9종 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`OPEN_BACKLOG=0`·`RECENT=5`·`src/main/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_13.md](archive/TASKS_PHASE_13.md)

- [x] `TASK-P13-QA-01` Phase 13 OCR 약물명 정규화 매칭·외용제 투여경로·Flyway `V4` 통합 E2E QA 검증 (완료일: 2026-11-20)
  - 핵심 결과: 독립 QA 통합 E2E 테스트(`Phase13QaEndToEndVerificationTest`)를 신설하여 OCR 특수문자 정규화·2/3차 폴백 매칭·특수문자 전용 스킵·원본 보존·기존 활성 약물 병용금기 DUR `DANGER` 자동 충돌 연동, `AdministrationRoute` 6종·`DosageUnit` `APPLY`/`GRAM` CRUD·하위 호환 `ORAL` 기본값·미지원 Enum `400`·5종 응답 DTO 전파, 비경구/혼재 정시·Snooze·`MISSED`·대리 완료(`CAREGIVER_TAKEN_ALERT`) Web Push `"사용"`/`"복용"`/`"복약"` 문구 분기를 교차 검증하고, PostgreSQL 18 신규 DB(`V1`~`V4`)·기존 `phillog` DB(`V4` 증분) `prod`(`ddl-auto: validate`) 실 API 라이브 스모크 및 `FEATURES.md` 갱신을 완료함.
  - 검증 범위: `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` 전체 80개 클래스 / 352개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `90.07%` / Instruction `91.06%`), PostgreSQL 18 + Redis 7 `prod` Flyway `V1`~`V4` 기동·실 API 스모크 통과(임시 DB 정리·잔여 임시 유저 0건), `src/main/` 무변경 및 UTF-8 무결성 확인.
  - 원문 링크: [TASKS_PHASE_13.md](archive/TASKS_PHASE_13.md)

- [x] `TASK-P13-DEV-02` 외용제 투여경로(`AdministrationRoute`)·도포 단위(`DosageUnit` `APPLY`/`GRAM`) 확장, Flyway `V4` 및 Web Push 문구 맥락화 구현 (완료일: 2026-11-20)
  - 핵심 결과: `AdministrationRoute` 6종, `DosageUnit` `APPLY`/`GRAM`(총 10종), Flyway `V4__phase13_medication_administration_route.sql`(`administration_route` 추가 및 `medications_dosage_unit_check` 10종 갱신), `Medication` 엔티티·요청/응답 DTO 7종 하위 호환 전파 및 `IntakeNotificationBatchService`·`IntakeLogService`·`PrnIntakeLogService` 비경구 약물 Web Push `"사용"` 문구 분기를 구현함.
  - 검증 범위: `Phase13OcrRouteIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 79개 클래스 / 349개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `89.96%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_13.md](archive/TASKS_PHASE_13.md)

- [x] `TASK-P13-DEV-01` 처방전 OCR 추출 약물명 특수문자 정규화 및 3단계 폴백 식약처 매칭 개선 구현 (완료일: 2026-11-20)
  - 핵심 결과: `MedicationOcrService`에 특수 구분자(`_`, `/`, `\`, `-`, `·`, `,`) 공백 치환 정규화 및 `LinkedHashSet` 기반 3단계 순차 폴백(정규화 전체 → 괄호·함량/단위 제거 핵심 품목명 → 첫 의미 토큰) 매칭을 구현하고 원본 `rawMedicationName` 보존 및 `durCheck` 자동 연동을 검증함.
  - 검증 범위: `MedicationOcrServiceTest`, `Phase13OcrRouteIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 79개 클래스 / 349개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `89.96%`, UTF-8 무결성 확인).
  - 원문 링크: [TASKS_PHASE_13.md](archive/TASKS_PHASE_13.md)

- [x] `TASK-P13-PM-01` Phase 13(OCR 약물명 정규화·폴백 매칭 & 외용제 투여경로·단위 확장) `SRS.md`/`API_SPEC.md` v1.9.0 개정, WBS 할당 및 프론트엔드 문서 동기화 (완료일: 2026-11-20)
  - 핵심 결과: 프론트엔드 개선 권장 사항(`BACKEND_RECOMMENDATIONS.md` 6~7절)을 수용해 OCR 특수문자 정규화·3단계 폴백 식약처 매칭, `AdministrationRoute` 6종·`DosageUnit` 10종(`APPLY`, `GRAM` 추가)·Flyway `V4`·Web Push `"사용"` 문구 맥락화를 `SRS.md`/`API_SPEC.md` v1.9.0에 확정 반영하고 Phase 13 WBS 4건(`DEV-01`~`DEV-02`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 3종 동기화를 완료함.
  - 검증 범위: 수정 문서 전체 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_13.md` 보관·`Recent Completions` 5건 제한(`OPEN_BACKLOG=4`) 및 `src/main/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_13.md](archive/TASKS_PHASE_13.md)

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
