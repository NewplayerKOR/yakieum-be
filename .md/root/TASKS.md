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

(현재 대기 중인 작업 없음)

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P16-PM-02` Phase 16 `약이음 (yakieum)` 리브랜딩 최종 검수, 백엔드·프론트엔드 전체 활성 문서 최종 현행화 및 릴리스 마감 (완료일: 2026-11-26)
  - 핵심 결과: `com.yakieum` 347개 Java 파일(`main` 262 / `test` 85)·20개 컨트롤러 64개 API·33개 `ErrorCode` 보존 및 코드·설정·워크플로우·배포 가이드 365개 파일 잔존 구 브랜드 0건을 최종 검수하고, 백엔드 활성 문서(`SRS.md`, `API_SPEC.md`, `README.md`, `AGENTS.md`, `REBRANDING_YAKIEUM_GUIDE.md`, `FEATURES.md`, `TASKS.md`, `TASKS_PHASE_16.md`) 및 프론트엔드 전달 문서 4종(`front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW,REBRANDING_YAKIEUM_GUIDE}.md`) 전체를 `약이음 (yakieum)` v2.0.0 완료 상태로 최종 동기화해 Phase 16 릴리스를 마감함.
  - 검증 범위: PM 독립 Gradle 재검증(JUnit `85개 클래스 / 370개 테스트` 100% 통과, Checkstyle 0건, JaCoCo Line `90.70%` / Instruction `91.83%`), 활성 문서 12종 UTF-8(No BOM)·`FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md`(`DIFF=6`)·`REBRANDING_YAKIEUM_GUIDE.md`(`DIFF=0`) 일치, `OPEN_BACKLOG=0`/`RECENT=5` 및 `src/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

- [x] `TASK-P16-QA-01` Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 잔존 키워드 전수 감사, 전체 회귀 및 `yakieum` DB 실서버 스모크 검증 (완료일: 2026-11-26)
  - 핵심 결과: 코드·설정·워크플로우·배포 가이드 365개 파일 전수 감사에서 잔존 구 브랜드(`phillog`/`phill-log`/`필로그`/`PL-`) **0건**을 확인하고, 전체 Gradle 회귀(`85개 클래스 / 370개 테스트`, Checkstyle 0건, JaCoCo Line `90.77%`, `yakieum-back-0.0.1-SNAPSHOT.jar`) 및 로컬 PostgreSQL 18 신규 `yakieum` DB + Redis 7 `prod`(`ddl-auto: validate`) Flyway `V1`~`V5` 기동·실 API 스모크(`/api/health` `yakieum-back`, `/actuator/health` 상세 미노출, `/actuator/prometheus` `application="yakieum-back"`, 초대 코드 `YI-`, CSV/JSON 내보내기 `yakieum-intake-...`)를 통과한 뒤 `FEATURES.md`를 `약이음 (yakieum)` 기준으로 현행화함.
  - 검증 범위: 전수 감사 365개 파일 0건, JUnit 85개 클래스 / 370개 테스트 100% 통과, 신규 `yakieum` DB Flyway `V1`~`V5`(`pg_trgm` GIN 5종)·`prod` 실 API 스모크(잔여 QA 계정 0건), 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

- [x] `TASK-P16-DEV-02` `약이음 (yakieum)` Tier 3 리브랜딩 (2) — 설정·Docker·프로퍼티/메트릭(`yakieum.*`)·대외 노출 문자열(`yakieum-back`, `YI-`, `yakieum-intake-`, 메일·OAuth2) 일괄 전환 (완료일: 2026-11-25)
  - 핵심 결과: `docker-compose.yml`, `.env.example`, `.env.prod.example`, `.github/workflows/{ci,deploy-cloudrun}.yml`(`yakieum`/`yakieum-back`), `DEPLOYMENT_GUIDE.md`, `application.yaml`(main/test), `V1__init.sql`, Spring 프로퍼티·조건 빈 10종(`yakieum.*`), 메트릭 4종(`yakieum.*`), 대외 노출 문자열(`yakieum-back`, `YI-`, `yakieum-intake-`, `"약이음 사용자"`, `"[약이음] 비밀번호 재설정 안내"`) 및 56개 테스트 파일 전면 전환(`OAuth2ClientTest` 폴백·`SmtpPasswordResetMailSenderTest` 추가)을 완료함.
  - 검증 범위: 전수 감사 잔존 구 브랜드 **0건**, Gradle Checkstyle(`main`/`test` 0건)·JUnit **85개 클래스 / 370개 테스트 100% 통과**·JaCoCo Line `90.77%`·변경 90개 파일 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 검증 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

- [x] `TASK-P16-DEV-01` `약이음 (yakieum)` Tier 3 리브랜딩 (1) — Java 루트 패키지 `com.phillog` → `com.yakieum` 346개 파일 전면 이전 및 빌드/메인 클래스 정비 (완료일: 2026-11-25)
  - 핵심 결과: `build.gradle.kts`(`group = "com.yakieum"`)·`settings.gradle.kts`(`rootProject.name = "yakieum-back"`) 전환, `src/main/java/com/phillog/**`(262개)·`src/test/java/com/phillog/**`(84개) 총 346개 Java 파일 `com.yakieum` 전면 이전(JPQL FQN 5곳 포함), `YakieumBackApplication`/`YakieumBackApplicationTests` 개명, 구 `com/phillog` 디렉터리 완전 제거 및 `Dockerfile` `bootJar`(`yakieum-back-0.0.1-SNAPSHOT.jar`, `Start-Class: com.yakieum.YakieumBackApplication`) 호환 확인을 완료함.
  - 검증 범위: Gradle 컴파일·Checkstyle(`main`/`test` 0건)·JUnit **84개 클래스 / 366개 테스트 100% 통과**·JaCoCo Line `90.41%`·`bootJar` 매니페스트 및 348개 파일 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 검증 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

- [x] `TASK-P16-PM-01` Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 `SRS.md`/`API_SPEC.md` v2.0.0 개정, WBS 할당 및 프론트엔드 문서 동기화 (완료일: 2026-11-25)
  - 핵심 결과: `main`을 `origin/main`(`b2f00dc`, Phase 14~15 반영 완료)으로 최신 동기화하고, 신규 브랜드 `약이음 (yakieum)` Tier 3 전면 리브랜딩 매핑(`com.yakieum`, `YakieumBackApplication`, `yakieum-back`, `yakieum.*`, Docker/DB `yakieum`, 초대코드 `YI-XXXX-XXXX`, 내보내기 `yakieum-intake-...`, 메일·OAuth2 기본 닉네임)을 `SRS.md`/`API_SPEC.md` v2.0.0에 확정 반영한 뒤 Phase 16 WBS 4건(`DEV-01`~`DEV-02`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/*` 3종 동기화를 완료함.
  - 검증 범위: 수정 문서 8종 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS_PHASE_16.md` 보관·`Recent Completions` 5건 제한(`OPEN_BACKLOG=4`) 및 `src/main/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_16.md](archive/TASKS_PHASE_16.md)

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
