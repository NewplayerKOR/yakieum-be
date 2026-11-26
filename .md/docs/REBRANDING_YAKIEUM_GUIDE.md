# 약이음 (`yakieum`) 리브랜딩 프론트엔드 전달 가이드

- **작성일**: 2026-11-25 (최종 갱신: 2026-11-26)
- **관련 Phase / 작업 ID**: Phase 16 (`TASK-P16-PM-01` ~ `TASK-P16-PM-02`)
- **적용 문서 버전**: `SRS.md` v2.0.0 / `API_SPEC.md` v2.0.0 / `FRONTEND_HANDOFF.md` v2.0.0
- **대상**: 프론트엔드(`front`) 개발 세션 및 운영/배포 담당자

---

## 1. 리브랜딩 사유 (Why Rebranding?)

1. **영문 철자 오류 해소**: 기존 명칭 `phill-log`는 의약품(알약)을 뜻하는 영문 `pill`이 아닌 `phill`로 오기되어 있었음.
2. **시중 동명 서비스 중복 회피**: 국내외 앱스토어·웹에 `필로그`, `pilllog` 및 후보로 검토했던 `약속`/`약-속`/`오늘약속` 등 동일 복약 관리 앱이 다수 이미 출시되어 있어 검색성(SEO)과 브랜드 고유성이 떨어짐.
3. **신규 브랜드 선정 — `약이음 (yakieum)`**:
   - **의미**: *"약과 사람(복용자·가족·보호자)을 잇다"* — 정시 복약 루틴, 다중 프로필 가족 케어, 식약처 DUR 안전성 연결이라는 본 서비스의 핵심 정체성을 직관적으로 담음.
   - **중복 검증**: 국내외 스토어·웹 기준 동일 복약 관리 앱 **0건** 확인 완료.

---

## 2. 백엔드 리브랜딩 변경 내역 (Tier 3 전면 전환)

백엔드는 기존 REST API URI(총 **64개 엔드포인트**)와 표준 **`ErrorCode`(33종)**, 요청/응답 JSON 구조는 **100% 유지**하면서 브랜드·식별자·패키지를 `약이음 (yakieum)`으로 전면 전환한다.

### 2.1 프론트엔드에 직접 영향이 있는 변경 사항 (필수 확인)

| 구분 | 기존 (`phill-log`) | 변경 (`yakieum`) | 프론트엔드 영향 및 대응 |
|---|---|---|---|
| **헬스체크 서비스명** (`GET /api/health`) | `"service": "phill-log-back"` | **`"service": "yakieum-back"`** | 헬스체크 서비스명 문자열을 검사하는 코드·테스트가 있다면 갱신 |
| **프로필 공유 초대 코드 접두사** (`POST .../shares/invite`) | `PL-XXXX-XXXX` | **`YI-XXXX-XXXX`** | 초대 코드 입력 placeholder, 정규식 유효성 검사(`^PL-` 등), 안내 문구를 `YI-`로 변경 |
| **복약 이력 CSV/JSON 다운로드 파일명** (`GET .../intake-logs/export`) | `phill-log-intake-{profileId}-{start}_{end}.csv\|json` | **`yakieum-intake-{profileId}-{start}_{end}.csv\|json`** | 서버 `Content-Disposition` 헤더를 그대로 쓰면 자동 반영; 클라이언트 fallback 파일명이 있다면 갱신 |
| **OAuth2 기본 닉네임** (소셜 프로필 이름 누락 시) | `"필로그 사용자"` | **`"약이음 사용자"`** | 별도 조치 불필요 (서버 반환값 노출) |
| **비밀번호 재설정 메일 제목·본문** | `[필로그] 비밀번호 재설정 안내` (`필로그(phill-log)`) | **`[약이음] 비밀번호 재설정 안내`** (`약이음(yakieum)`) | 로그인/비밀번호 찾기 안내 문구의 서비스명 일치화 |

### 2.2 백엔드 내부·인프라 변경 사항 (참고용)

| 구분 | 기존 값 | 변경 값 |
|---|---|---|
| **Java 루트 패키지 / Gradle `group`** | `com.phillog` | `com.yakieum` (기존 346개 전면 이전 + 테스트 보강 총 347개 Java 파일) |
| **메인 애플리케이션 클래스** | `PhillLogBackApplication` | `YakieumBackApplication` |
| **프로젝트명 (`settings.gradle.kts`)** | `phill-log-back` | `yakieum-back` |
| **Spring 설정 / Prometheus 메트릭 prefix** | `phillog.*` | `yakieum.*` |
| **로컬 Docker / DB / 계정 / 볼륨** | `phill-log-local`, `phillog-postgres`, `phillog-redis`, `phillog`, `phillog_user` | `yakieum-local`, `yakieum-postgres`, `yakieum-redis`, `yakieum`, `yakieum_user` |
| **기본 발신 이메일 / VAPID Subject** | `no-reply@phillog.com`, `mailto:admin@phillog.com` | `no-reply@yakieum.com`, `mailto:admin@yakieum.com` |
| **CI/CD · 운영 배포 가이드** | `phill-log` / `phill-log-back` / `phill-log.ttagyulab.com` | `yakieum` / `yakieum-back` / `yakieum.ttagyulab.com` (`.github/workflows/*`, `.env.prod.example`, `DEPLOYMENT_GUIDE.md`) |

---

## 3. 프론트엔드 권장 리브랜딩 체크리스트

1. **앱 메타데이터 & PWA**:
   - `index.html` `<title>`, `<meta name="description">`, OG 태그: `필로그` → **`약이음`**
   - `public/manifest.json` (`name`, `short_name`, `description`): `약이음` / `yakieum`
   - 앱 로고·파비콘·스플래시·홈 화면 설치 안내 문구 및 Service Worker(`public/sw.js`) 기본 알림 제목/태그/캐시명(`yakieum-app-shell-...`) 갱신
2. **UI 문구 및 입력 가이드**:
   - 온보딩, 로그인/회원가입, 비밀번호 찾기, 푸터/약관, 빈 상태 문구 내 `필로그` → **`약이음`**
   - 가족 공유 초대 코드 입력 placeholder 및 검증 정규식: `PL-XXXX-XXXX` → **`YI-XXXX-XXXX`**
   - 오프라인 저장소(`localStorage`) 키(`phill-log-last-user`, `phill-log-offline-intake-queue` 등)를 `yakieum-*`로 변경할 경우 기존 키 마이그레이션 또는 1회 초기화 처리 검토
3. **API 연동 & 환경변수**:
   - API URI(`/api/v1/**`, `/api/health`)와 쿠키명(`refresh_token`), `ErrorCode` 33종은 **변경 없음**.
   - 운영 도메인 전환 시점(`phill-log.ttagyulab.com` → `yakieum.ttagyulab.com`, `phill-log-api.ttagyulab.com` → `yakieum-api.ttagyulab.com` 등)에는 프론트엔드 `VITE_API_BASE_URL`, 백엔드 `CORS_ALLOWED_ORIGINS`, 카카오/구글 OAuth2 Redirect URI를 **동시에** 업데이트해야 함.

---

## 4. 진행 일정 및 백엔드 반영 상태

- **현재 상태**: **백엔드 Phase 16 `약이음 (yakieum)` Tier 3 전면 리브랜딩 완료** (2026-11-26, `TASK-P16-PM-01` ~ `TASK-P16-PM-02` 전체 완료).
- **완료된 백엔드 작업 및 검증 결과**:
  - `[x] TASK-P16-PM-01`: `SRS.md`/`API_SPEC.md` v2.0.0 사전 계약 확정 및 Phase 16 WBS 할당
  - `[x] TASK-P16-DEV-01`: `com.yakieum` 346개 Java 파일 패키지 전면 이전 및 `YakieumBackApplication`/`yakieum-back` 빌드 정비
  - `[x] TASK-P16-DEV-02`: 설정·Docker·Flyway·CI/CD·`yakieum.*` 프로퍼티/메트릭·대외 문자열(`yakieum-back`, `YI-`, `yakieum-intake-`, `"약이음 사용자"`, `"[약이음] 비밀번호 재설정 안내"`) 전면 전환 및 단위 테스트 보강
  - `[x] TASK-P16-QA-01`: 코드·설정·워크플로우·배포 가이드 365개 파일 잔존 구 브랜드 0건 감사, 전체 회귀(`85개 클래스 / 370개 테스트`, Checkstyle 0건, JaCoCo Line `90.77%`, `yakieum-back-0.0.1-SNAPSHOT.jar`) 및 로컬 PostgreSQL 18 신규 `yakieum` DB + Redis 7 `prod` Flyway `V1`~`V5` 실서버 스모크 통과
  - `[x] TASK-P16-PM-02`: 최종 검수(`85개 클래스 / 370개 테스트` 재검증, JaCoCo Line `90.70%`), 백엔드·프론트엔드 전체 활성 문서(`SRS.md`, `API_SPEC.md`, `README.md`, `FEATURES.md`, `AGENTS.md`, `TASKS.md`, `front/.md/docs/*`) v2.0.0 최종 완료 동기화
