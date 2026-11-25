# TASKS_PHASE_15.md - Phase 15 완료 작업 보관 기록

## Phase 15: GCP Cloud Run + Neon + Upstash 서버리스 운영 배포 환경 준비

- [x] `TASK-P15-QA-01` (Phase 15 / QA / DevOps / P1) `https://phill-log-api.ttagyulab.com` 실 운영 배포 E2E 스모크 및 보안·CORS·낱알 카탈로그 적재 검증 (완료일: 2026-11-25)
  - 목표: GCP Cloud Run(`asia-northeast1`) · Neon PostgreSQL · Upstash TLS Redis · `ttagyulab.com` 도메인 인프라 구축 및 배포 완료 후, 운영 API 헬스체크·TLS·Actuator 외부 차단·Vercel CORS/Same-Site 쿠키 왕복·Flyway `V1`~`V5` 및 식약처 낱알 카탈로그 적재를 최종 검증한다.
  - 실제 결과:
    - **Neon DB 스키마 및 낱알 카탈로그 적재**: Flyway `V1`~`V5` 전체 적용(`success=t`) 확인 후 식약처 낱알 마스터 **25,502건** 적재(`COPY 25502`, 시퀀스 동기화 및 `ANALYZE` 완료). 실측 용량 `pill_identification_items` **20 MB**(테이블 `8,152 kB` + 인덱스 9종 `12 MB`), Neon DB 전체 **29 MB**(무료 티어 500 MB의 5.8%). Redis에는 카탈로그 원본이 저장되지 않으며 검색 결과 페이지만 6시간 TTL 캐싱.
    - **헬스체크 및 Actuator 보안 차단**: `GET /api/health` `200 OK`, `GET /actuator/health` `200 OK`(`{"groups":["liveness","readiness"],"status":"UP"}`, 상세 미노출), `GET /actuator/prometheus` 미인증 외부 `401 Unauthorized` 및 인증 외부(Bearer JWT) `403 Forbidden` 차단 확인.
    - **CORS 및 Same-Site 쿠키 왕복**: `OPTIONS /api/v1/auth/login` 허용 Origin(`https://phill-log.ttagyulab.com`) `200 OK`(`Access-Control-Allow-Credentials: true`, `Content-Disposition` 포함 노출 헤더 확인) 및 비허용 Origin(`https://evil.example.com`) `403 Forbidden`(`ACAO` 미반환) 확인. 임시 QA 계정 `POST /api/v1/auth/signup`(`201`) -> `Set-Cookie: refresh_token=***; Path=/api/v1/auth; Max-Age=1209600; Secure; HttpOnly; SameSite=Lax` -> `POST /api/v1/auth/refresh`(`200`, 쿠키 로테이션) 왕복 검증 완료.
    - **운영 낱알 검색 및 Redis 캐시 히트**: `GET /api/v1/drugs/identify?shape=원형&color=하양&page=0&size=5` 1회차 `200 OK`(`totalElements=7337`, `987ms`) 및 2회차 Redis 캐시 히트 `200 OK`(`450ms`) 확인.
    - **테스트 데이터 정리**: 임시 QA 계정 `DELETE /api/v1/users/me`(`200`) 탈퇴 및 Neon DB `users` 잔여 QA 계정 `0건` 확인.
  - 검증 범위: 실 운영 `https://phill-log-api.ttagyulab.com` 라이브 E2E 스모크 전 항목 통과, `src/main/` 무변경, 문서(`TASKS.md`, `TASKS_PHASE_15.md`, `DEPLOYMENT_GUIDE.md`) UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.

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
