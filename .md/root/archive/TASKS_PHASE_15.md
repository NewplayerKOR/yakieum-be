# TASKS_PHASE_15.md - Phase 15 완료 작업 보관 기록

## Phase 15: GCP Cloud Run + Neon + Upstash 서버리스 운영 배포 환경 준비

- [x] `TASK-P15-OPS-01` (Phase 15 / QA / DevOps / P1) GCP Cloud Run · Neon · Upstash · DNS(`ttagyulab.com`) · Vercel 수동 인프라 구축 상세 가이드(`.md/docs/DEPLOYMENT_GUIDE.md`) 작성 (완료일: 2026-11-24)
  - 목표: 사용자가 직접 각 클라우드 콘솔에 접속해 무료/초저비용 운영 인프라를 처음부터 끝까지 구축하고 첫 자동 배포를 마칠 수 있도록 단계별 상세 런북을 제공한다.
  - 실제 결과: `.md/docs/DEPLOYMENT_GUIDE.md`를 신설하여 Step 1~10(Neon PostgreSQL 생성 및 JDBC URL 분리, Upstash TLS Redis 생성, GCP 프로젝트·예산 경보($1/$2.5/$5)·Artifact Registry 정리 정책(최신 2개 유지)·Service Account 키 발급, Cloud Run 서비스 생성·환경변수 등록, GitHub Secrets 등록 및 첫 자동 배포, `phill-log-api.ttagyulab.com` / `phill-log.ttagyulab.com` DNS 및 Google 관리형 SSL 매핑, Kakao/Google OAuth2 Redirect URI 등록, 식약처 낱알 카탈로그 Neon DB 최초 1회 적재, 배포 후 최종 검증 체크리스트)을 클릭 단위로 문서화함.
  - 검증 범위: `.md/docs/DEPLOYMENT_GUIDE.md` UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.

- [x] `TASK-P15-DEV-01` (Phase 15 / DEV / P1) GCP Cloud Run · Neon PostgreSQL · Upstash Redis 호환 백엔드 설정(`application.yaml`, `Dockerfile`, `.env.prod.example`) 및 GitHub Actions CD 워크플로우(`.github/workflows/deploy-cloudrun.yml`) 구축 (완료일: 2026-11-24)
  - 목표: 서울 리전(`asia-northeast3`) Cloud Run 서버리스 운영 환경과 외부 무료 DB(Neon)·Redis(Upstash TLS) 및 `phill-log.ttagyulab.com` / `phill-log-api.ttagyulab.com` 도메인 연동을 코드·설정 수준에서 완비한다.
  - 실제 결과:
    - `src/main/resources/application.yaml`: `server.port: ${PORT:${SERVER_PORT:8080}}`, `server.forward-headers-strategy: ${FORWARD_HEADERS_STRATEGY:framework}`, `spring.datasource.url: ${DB_URL:jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:phillog}}`, HikariCP 서버리스 풀 기본값(`DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE`, `DB_POOL_IDLE_TIMEOUT_MS`, `DB_POOL_MAX_LIFETIME_MS`), `spring.data.redis.ssl.enabled: ${REDIS_SSL_ENABLED:false}` 추가(로컬·테스트 100% 하위 호환).
    - `Dockerfile`: `HEALTHCHECK`가 `PORT`와 `SERVER_PORT`를 모두 수용하도록 보완.
    - `.env.prod.example`: `phill-log.ttagyulab.com` / `phill-log-api.ttagyulab.com` + Neon + Upstash 기준 운영 환경변수 템플릿 신설.
    - `.github/workflows/deploy-cloudrun.yml`: `main` 푸시/수동 실행 시 Gradle `check` -> Artifact Registry 이미지 빌드·푸시 -> Cloud Run 무중단 배포 -> `/api/health` 스모크 검증 파이프라인 구축.
  - 검증 범위: `.\gradlew.bat check jacocoTestReport --no-daemon` (`BUILD SUCCESSFUL in 50s`, 전체 84개 클래스 / 366개 테스트 100% 통과, Checkstyle 0건), `docker build --tag phill-log-back:cloudrun-check .` 멀티스테이지 이미지 빌드 성공, 전체 수정 파일 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.
