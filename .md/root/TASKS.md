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

현재 진행 중인 작업 없음.

---

## 2. Backlog (대기 중인 작업)

### [QA / DevOps]

- [ ] `TASK-P19-QA-01` Phase 19 Cloud Run `/secrets/.env[.properties]` SMTP 바인딩 핫픽스 전체 회귀, 파일 볼륨 경로 `prod` 실기동 스모크 및 `FEATURES.md` 현행화
  - **Phase**: Phase 19 | **담당**: QA / DevOps | **우선순위**: P1
  - **선행 조건**: `TASK-P19-DEV-01` 완료
  - **목표**: 전체 Gradle 회귀(`check`, `jacocoTestReport`, `bootJar`)와 함께, OS 환경변수에 `SPRING_MAIL_*`를 일절 주입하지 않고 오직 `--spring.config.import=file:<임시 .env>[.properties]` 파일 경로만으로 `prod` `bootJar`를 기동해 루프백 SMTP 실발송(UTF-8 발신자 표시명 `"약이음"` 깨짐 없음)·`SPRING_MAIL_HOST` 누락 Fail-Fast를 검증하고 `FEATURES.md`를 현행화한다.
  - **완료 기준 (DoD)**:
    - `.\gradlew.bat check jacocoTestReport bootJar --no-daemon` 전체 테스트 100% 통과(Checkstyle 0건, JaCoCo 회귀 없음).
    - OS `SPRING_MAIL_*` 미주입 + `--spring.config.import=file:...[.properties]` `prod` 실기동 스모크에서 `fromName=약이음` 정상 기동·루프백 SMTP UTF-8 수신·`SPRING_MAIL_HOST` 누락 Fail-Fast 및 잔여 QA 데이터 0건 확인.
    - `FEATURES.md` 변경 이력 반영 및 `TASKS_PHASE_19.md` 원문 보관 완료.

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P19-DEV-01` Cloud Run `/secrets/.env[.properties]` SMTP 바인딩 복구(`application.yaml`), 파일 import 회귀·키 정합성 감시 테스트 신설 및 ISO-8859-1 한글 발신자명 가이드 정비 (완료일: 2026-11-27)
  - 핵심 결과: `application.yaml` `spring.mail` 블록에 `host`/`port`/`username`/`password` `${SPRING_MAIL_*}` 브리지 4종을 추가해 Cloud Run 비밀 볼륨(`/secrets/.env[.properties]`)과 OS 환경변수 양쪽에서 `JavaMailSender` 자동 구성을 복구하고, 수정 전 장애(`JavaMailSender is not configured`) 재현 후 `SmtpMailPropertiesImportIntegrationTest`(파일 import 정상 바인딩·UTF-8 `"약이음"`·`\uXXXX`·Fail-Fast·비활성 호환)·`EnvProdExampleBindingConsistencyTest`(79개 키 브리지 및 활성 ASCII 정합성)를 신설했으며 `.env.prod.example`·`.env.example`·`DEPLOYMENT_GUIDE.md` Step 12에 `ISO-8859-1` 한글 표시명 주의사항을 반영함.
  - 검증 범위: Checkstyle(`main`/`test`) 0건, JUnit **97개 클래스 / 427개 테스트 100% 통과**(신규 2개 클래스 / 6개 테스트 포함), JaCoCo Line `91.38%` / Instruction `92.56%` / Branch `71.89%`, `bootJar`(`94.7 MB`), 수정·신설 파일 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료.
  - 원문 링크: [TASKS_PHASE_19.md](archive/TASKS_PHASE_19.md)

- [x] `TASK-P19-PM-01` Cloud Run `yakieum-back-00010-lmg` `JavaMailSender is not configured` 기동 실패 원인 확정 및 Phase 19 P0 핫픽스 WBS 할당 (완료일: 2026-11-27)
  - 핵심 결과: `spring-boot-mail-4.1.2.jar`·`spring-boot-4.1.2.jar` 바이트코드 및 `.env.prod` 원시 바이트·84개 키 전수 감사를 통해 기동 실패 주원인(`application.yaml`의 `/secrets/.env[.properties]`용 `SPRING_MAIL_{HOST,PORT,USERNAME,PASSWORD}` 4개 브리지 누락)과 잠재 결함(`.properties` `ISO-8859-1` 한글 발신자명 깨짐)을 확정하고, `TASKS.md` Backlog에 Phase 19 핫픽스 2건(`TASK-P19-DEV-01` P0, `TASK-P19-QA-01` P1)을 할당함.
  - 검증 범위: 바이트코드(`javap`)·원시 바이트(`ReadAllBytes`) 검증, 수정·신설 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·`OPEN_BACKLOG=2`·`RECENT=5`·`src/` 무변경·시크릿 미노출 확인 완료.
  - 원문 링크: [TASKS_PHASE_19.md](archive/TASKS_PHASE_19.md)

- [x] `TASK-P18-PM-02` Phase 18 최종 검수, 백엔드·프론트엔드 활성 문서 최종 동기화 및 릴리스 마감 (완료일: 2026-11-27)
  - 핵심 결과: Phase 18 운영 Mail Sender 하드닝 및 Cloudflare R2 프로필 아바타 이미지(Flyway `V6`, 21개 컨트롤러 70개 API·35개 `ErrorCode`, DTO 3종 `profileImageUrl` 전파, `DEPLOYMENT_GUIDE.md` Step 12~13) 완료 산출물을 최종 검수하고, `SRS.md`/`API_SPEC.md` v2.2.0(`5.2`/`11.1` JSON 예시 `profileImageUrl` 및 `4.2` 컬럼 보강 포함)·`README.md`·`FEATURES.md`·`TASKS.md`·`archive/TASKS_PHASE_18.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 전체를 v2.2.0 완료 상태로 최종 동기화해 Phase 18을 마감함.
  - 검증 범위: PM 독립 Gradle 재검증(JUnit `95개 클래스 / 421개 테스트` 100% 통과, Checkstyle 0건, JaCoCo Line `91.38%` / Instruction `92.56%`, `bootJar` `94.70 MB`), 활성 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md`(`DIFF=6`) 100% 일치, `OPEN_BACKLOG=0`/`RECENT=5` 및 `src/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_18.md](archive/TASKS_PHASE_18.md)

- [x] `TASK-P17-PM-02` Phase 17 최종 검수, 백엔드·프론트엔드 활성 문서 최종 동기화 및 릴리스 마감 (완료일: 2026-11-27)
  - 핵심 결과: Phase 17 서버리스 알림 파이프라인 정상화(내부 트리거 3종·`X-Scheduler-Secret` Fail-Closed·Upstash Redis Smart Gate·`alarmEnabled` 필터·`VapidWebPushSender` `AES128GCM`/`Urgency: HIGH`·Cloud Run 응답 전 제한 시간 대기·`POST /api/v1/notifications/test`·`DEPLOYMENT_GUIDE.md` Step 11) 완료 산출물을 최종 검수하고, `SRS.md`·`API_SPEC.md`·`README.md`·`FEATURES.md`·`TASKS.md`·`archive/TASKS_PHASE_17.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`를 완료 상태로 최종 동기화해 Phase 17을 마감함.
  - 검증 범위: PM 독립 Gradle 재검증(JUnit `95개 클래스 / 421개 테스트` 100% 통과, Checkstyle 0건, JaCoCo Line `91.38%`), 활성 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md`(`DIFF=6`) 100% 일치, `OPEN_BACKLOG=0`/`RECENT=5` 및 `src/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_17.md](archive/TASKS_PHASE_17.md)

- [x] `TASK-P18-QA-01` Phase 18 Mail Sender 하드닝 및 Cloudflare R2 프로필 이미지(Flyway `V6`) 전체 회귀·`prod` 실기동 검증 및 `FEATURES.md` 현행화 (완료일: 2026-11-26)
  - 핵심 결과: 독립 Gradle 회귀 재실행 및 기존 `yakieum` DB(`V5`→`V6` 증분)·신규 클린 DB(`V1`~`V6`) PostgreSQL 18 + Redis 7 + 실 `CloudflareR2StorageClient`·`SmtpPasswordResetMailSender` `prod`(`ddl-auto: validate`) 실기동 스모크 57항목 전량 통과(JPEG `800×600`→`512×384` 축소·EXIF 제거, 알파 PNG 보존, 교체/삭제/프로필 삭제/회원탈퇴 `AFTER_COMMIT` R2 정리, DTO 3종 `profileImageUrl` 전파·`profileImageKey` 비노출, `VIEWER` `403`·매직 바이트 `400`·R2 장애 `502`·분당 10회 `429`, SMTP 실패 시 고아 토큰 정리·HTML/Plain 멀티파트·XSS 이스케이프·토큰 확정 및 구 토큰 즉시 `401` 무효화, 잔여 QA 데이터 `0`건) 후 `FEATURES.md`를 현행화함.
  - 검증 범위: Checkstyle(`main`/`test`) 0건, JUnit **95개 클래스 / 421개 테스트 100% 통과**(Phase 18 핵심 12개 클래스 / 58개 테스트 포함), JaCoCo Line `91.38%` / Instruction `92.56%` / Branch `71.87%`, `bootJar`(`94.7 MB`), 기존·신규 DB `prod` 실기동 스모크 57/57 통과(`users=0`), `src/` 무변경 및 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.
  - 원문 링크: [TASKS_PHASE_18.md](archive/TASKS_PHASE_18.md)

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
