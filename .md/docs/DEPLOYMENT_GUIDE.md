# 약이음(yakieum) GCP Cloud Run 운영 배포 상세 가이드

본 문서는 `yakieum-back`을 **월 $0 ~ $1 미만**의 포트폴리오 운영 환경으로 직접 구축하기 위한 단계별 체크리스트 가이드입니다.

- **백엔드 API**: `https://yakieum-api.ttagyulab.com` (GCP Cloud Run · 도쿄 리전 `asia-northeast1` — Cloud Run 무료 커스텀 도메인 매핑 지원 리전)
- **프론트엔드**: `https://yakieum.ttagyulab.com` (Vercel)
- **데이터베이스**: Neon PostgreSQL (무료 티어 · 0.5GB · `pg_trgm` 지원)
- **캐시/토큰 저장소**: Upstash Redis (무료 티어 · 월 50만 커맨드 · TLS)
- **오브젝트 스토리지**: Cloudflare R2 (무료 티어 · 월 10GB · Egress `$0` · 커스텀 도메인 `https://media.ttagyulab.com`)
- **트랜잭션 메일**: Resend SMTP (무료 티어 · 월 3,000통 / 일 100통 · `ttagyulab.com` SPF/DKIM 인증, Brevo·Gmail 호환)
- **자동 배포(CD)**: GitHub Actions (`.github/workflows/deploy-cloudrun.yml`) -> GCP Artifact Registry -> Cloud Run

---

## 전체 구축 순서 (예상 소요 시간: 약 40~60분)

1. **Neon PostgreSQL** 프로젝트 생성 및 JDBC URL 확보
2. **Upstash Redis** 생성 및 호스트·포트·비밀번호 확보
3. **GCP 프로젝트 생성 + 무료 유지 안전장치(예산 경보 & Artifact Registry 정리 정책)**
4. **GCP API 활성화 + Artifact Registry + 배포용 Service Account 생성**
5. **Cloud Run 서비스 최초 생성 및 환경변수 등록**
6. **GitHub Secrets 등록 및 첫 자동 배포 실행**
7. **커스텀 도메인 연결 (`yakieum-api.ttagyulab.com` & `yakieum.ttagyulab.com`)**
8. **외부 서비스 운영 Redirect URI 등록 (Kakao / Google OAuth2)**
9. **식약처 낱알 카탈로그(약 25,500건) Neon DB 최초 1회 적재 및 최종 검증**
10. **배포 완료 후 최종 검증 체크리스트**
11. **서버리스 복약 알림 스케줄러 구성 (GCP Cloud Scheduler 무료 3 Job + Redis Smart Gate)**
12. **비밀번호 재설정 운영 SMTP 구성 (Resend + Cloudflare DNS, Brevo/Gmail 호환)**
13. **프로필 이미지 오브젝트 스토리지 구성 (Cloudflare R2 + 커스텀 도메인 `media.ttagyulab.com`)**

---

## Step 1. Neon PostgreSQL 생성 (무료)

1. [https://neon.tech](https://neon.tech) 접속 후 GitHub 또는 Google 계정으로 로그인합니다.
2. **Create a project** 클릭:
   - **Project name**: `yakieum-prod`
   - **Postgres version**: 최신 버전(17 또는 18; `pg_trgm` 기본 지원)
   - **Cloud provider / Region**: **AWS Asia Pacific (Singapore) `ap-southeast-1`** (한국과 가장 가까운 무료 리전)
   - **Database name**: `neondb` (기본값 유지 가능)
3. 생성 후 대시보드의 **Connect** 버튼을 클릭합니다.
   - **중요**: 상단 토글에서 **Connection pooling** 옵션을 **끄고(Direct connection)** 또는 켠 상태의 호스트를 확인합니다.
   - Flyway 마이그레이션 안정성을 위해 **Direct connection** URL 사용을 권장합니다.
   - 예시 형식:
     ```text
     postgresql://neondb_owner:PASSWORD@ep-xxxx-xxxx.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
     ```
4. 위 값을 Spring Boot용 3개 값으로 분리해 메모장에 정리해 둡니다(절대 Git에 저장 금지):
   - `DB_URL`: `jdbc:postgresql://ep-xxxx-xxxx.ap-southeast-1.aws.neon.tech/neondb?sslmode=require` (앞에 `jdbc:` 추가, `user:pass@` 부분 제거!)
   - `DB_USERNAME`: `neondb_owner`
   - `DB_PASSWORD`: `(발급된 비밀번호)`

---

## Step 2. Upstash Redis 생성 (무료)

1. [https://upstash.com](https://upstash.com) 접속 후 로그인합니다.
2. **Redis** 탭 -> **Create Database** 클릭:
   - **Name**: `yakieum-redis`
   - **Type**: **Regional**
   - **Region**: **ap-northeast-1 (Tokyo)** 또는 **ap-southeast-1 (Singapore)**
   - **Plan**: **Free**
3. 생성 완료 후 데이터베이스 상세 화면의 **Connect** -> **Redis CLI / Details**에서 아래 3개 값을 메모합니다:
   - `REDIS_HOST`: `xxxx-xxxx.upstash.io` (호스트명만)
   - `REDIS_PORT`: `6379` (보통 6379)
   - `REDIS_PASSWORD`: `(Password 복사 버튼 클릭)`
   - `REDIS_SSL_ENABLED`: `true` (**필수!** Upstash는 TLS 연결을 요구합니다.)

---

## Step 3. GCP 프로젝트 생성 및 비용 안전장치 설정

1. [https://console.cloud.google.com](https://console.cloud.google.com) 접속 및 Google 계정 로그인.
2. 상단 프로젝트 선택 드롭다운 -> **새 프로젝트(New Project)**:
   - **프로젝트 이름**: `yakieum-prod`
   - **프로젝트 ID**: 자동 생성되거나 `yakieum-prod-xxxx` 형태로 지정 -> **`GCP_PROJECT_ID`로 메모**
3. **결제(Billing) 연결**:
   - Cloud Run 사용을 위해서는 결제 계정(카드) 등록이 필요하지만, 무료 할당량 내에서는 요금이 청구되지 않습니다.
4. **예산 경보(Budget Alert) 설정 (필수 안전장치)**:
   - 좌측 메뉴 -> **결제(Billing)** -> **예산 및 알림(Budgets & alerts)** -> **예산 만들기(Create budget)**
   - 이름: `yakieum-monthly-guard`
   - 금액: **$5** (또는 원화 7,000원)
   - 알림 기준: **20% ($1), 50% ($2.5), 100% ($5)** 도달 시 이메일 알림 체크 -> 저장.
   - 이렇게 해두면 예상치 못한 과금이 발생하기 전에 즉시 메일로 인지할 수 있습니다.

---

## Step 4. GCP API 활성화 · Artifact Registry · Service Account 생성

### 4-1. 필수 API 3개 활성화
좌측 메뉴 -> **API 및 서비스(APIs & Services)** -> **라이브러리(Library)** 에서 아래 3개를 검색해 **사용(Enable)** 클릭:
1. **Cloud Run Admin API**
2. **Artifact Registry API**
3. **Cloud Build API** (선택, Cloud Run 콘솔 편의용)

### 4-2. Artifact Registry 저장소 생성 (Docker 이미지 저장소)
1. 좌측 메뉴 -> **Artifact Registry** -> **저장소 만들기(Create repository)**:
   - **이름**: `yakieum` (`.github/workflows/deploy-cloudrun.yml`의 `ARTIFACT_REGISTRY_REPO`와 일치해야 함)
   - **형식**: `Docker`
   - **위치 유형**: `리전(Region)` -> **`asia-northeast1 (도쿄)`**
   - **정리 정책(Cleanup policies)** (무료 0.5GB 유지 핵심!):
     - 생성 후 저장소 클릭 -> **정리 정책 수정(Edit cleanup policies)** -> **정책 추가**:
       - 정책 유형: **최신 버전 유지(Keep most recent versions)** -> **유지 개수 `2`** (항상 최신 2개 이미지만 남기고 이전 이미지 자동 삭제하여 스토리지 비용 $0 유지!)

### 4-3. GitHub Actions 배포용 Service Account 생성
1. 좌측 메뉴 -> **IAM 및 관리자(IAM & Admin)** -> **서비스 계정(Service Accounts)** -> **서비스 계정 만들기**:
   - **이름**: `github-actions-deployer`
   - **역할(Roles)** 3개 부여:
     1. `Cloud Run 관리자` (`roles/run.admin`)
     2. `Artifact Registry 작성자` (`roles/artifactregistry.writer`)
     3. `서비스 계정 사용자` (`roles/iam.serviceAccountUser`)
2. 생성된 서비스 계정 클릭 -> **키(Keys)** 탭 -> **키 추가(Add key)** -> **새 키 만들기(Create new key)** -> **JSON** 선택 후 다운로드.
   - **주의**: 반드시 **JSON** 형식을 선택해야 합니다(**P12** 바이너리 키를 선택해 붙여넣으면 GitHub Actions에서 `failed to parse service account key JSON credentials` 오류가 발생합니다).
   - 다운로드된 `*.json` 파일을 메모장/VS Code로 열어 `{`로 시작하고 `}`로 끝나는 평문 JSON(`"type": "service_account"` 포함) 전체를 Step 6의 GitHub Secret `GCP_SA_KEY`에 붙여넣은 뒤, 로컬 PC에서는 삭제하거나 안전하게 보관하세요.

---

## Step 5. Cloud Run 서비스 최초 생성 및 환경변수 등록

GitHub Actions가 이미지를 배포하기 전에, Cloud Run 서비스 껍데기와 환경변수를 콘솔에서 1회 생성해 두면 이후 배포 시 환경변수가 그대로 유지됩니다.

1. 좌측 메뉴 -> **Cloud Run** -> **서비스 만들기(Create service)** 클릭:
   - **컨테이너 이미지 URL**: 일단 `us-docker.pkg.dev/cloudrun/container/hello` (샘플 이미지로 서비스 틀만 먼저 생성, Step 6에서 실제 `yakieum-back` 이미지로 교체됨)
   - **서비스 이름**: `yakieum-back` (`.github/workflows/deploy-cloudrun.yml`의 `CLOUD_RUN_SERVICE`와 일치해야 함)
   - **리전**: **`asia-northeast1 (도쿄)`** (주의: 서울 `asia-northeast3`은 무료 커스텀 도메인 매핑 미지원)
   - **인증**: **인증되지 않은 호출 허용(Allow unauthenticated invocations)** 선택 (공개 API 서버이므로 필수)
   - **CPU 할당 및 가격 책정**: **요청 처리 중에만 CPU 할당(CPU is only allocated during request processing)** 선택 (무료 티어 유지 핵심!)
   - **자동 확장(Autoscaling)**:
     - 최소 인스턴스 수: **`0`** (1 이상으로 설정하면 상시 과금됨!)
     - 최대 인스턴스 수: **`2`** (트래픽 폭주 과금 방지)
   - **컨테이너, 네트워킹, 보안** 펼쳐서 설정:
     - **컨테이너 포트**: `8080`
     - **메모리**: **`1 GiB`**
     - **CPU**: **`1`**
     - **요청 제한 시간**: `90`초 (처방전 OCR 60초 타임아웃 대비 여유 확보)
     - **요청당 최대 동시 요청 수**: `40`
2. 같은 화면의 **변수 및 보안 비밀(Variables & Secrets)** 탭에서 `.env.prod.example`을 참고하여 환경변수를 등록합니다.
   - **최소 필수 환경변수 목록**:
     | 변수명 | 예시 값 / 설명 |
     | :--- | :--- |
     | `SPRING_PROFILES_ACTIVE` | `prod` |
     | `FORWARD_HEADERS_STRATEGY` | `framework` |
     | `DB_URL` | Step 1의 `jdbc:postgresql://...neondb?sslmode=require` |
     | `DB_USERNAME` | Step 1의 Neon 사용자명 |
     | `DB_PASSWORD` | Step 1의 Neon 비밀번호 |
     | `DB_POOL_MAX_SIZE` | `5` |
     | `DB_POOL_MIN_IDLE` | `0` (`prod` 프로파일 기본값 `0`, Neon 5분 자동 절전 보호 필수) |
     | `DB_POOL_IDLE_TIMEOUT_MS` | `30000` (`prod` 프로파일 기본값 30초, 유휴 커넥션 즉시 반납으로 절전 진입 가속) |
     | `REDIS_HOST` | Step 2의 Upstash 호스트 |
     | `REDIS_PORT` | `6379` |
     | `REDIS_PASSWORD` | Step 2의 Upstash 비밀번호 |
     | `REDIS_SSL_ENABLED` | `true` |
     | `JWT_SECRET` | 32바이트 이상 랜덤 문자열 (PowerShell: `[Convert]::ToBase64String((1..48 \| ForEach-Object { Get-Random -Max 256 }))`) |
     | `JWT_COOKIE_SECURE` | `true` |
     | `CORS_ALLOWED_ORIGINS` | `https://yakieum.ttagyulab.com` |
     | `SCHEDULING_ENABLED` | `false` (내장 `@Scheduled` 비활성화, Step 11의 Cloud Scheduler HTTP 트리거 사용) |
     | `SCHEDULER_TRIGGER_SECRET` | 32바이트 이상 랜덤 문자열 (Step 11의 Cloud Scheduler `X-Scheduler-Secret` 헤더와 동일) |
     | `SCHEDULER_DUE_CACHE_ENABLED` | `true` (Upstash Redis Smart Gate 유휴 스킵 활성화) |
     | `VAPID_ENABLED` / `VAPID_PUBLIC_KEY` / `VAPID_PRIVATE_KEY` | Web Push 실발송 활성화 시 `true` 및 P-256 VAPID 키쌍 등록 |
     | `VAPID_SUBJECT` / `VAPID_AWAIT_DISPATCH_TIMEOUT_MS` | `mailto:admin@ttagyulab.com` / `8000` (응답 전 Push 완료 대기 제한 시간 ms) |
     | `MFDS_API_SERVICE_KEY` | 식약처 공공데이터포털 인증키 |
     | `MFDS_PILL_ID_ENABLED` | `true` |
     | `MFDS_PILL_ID_SYNC_ON_STARTUP` | `false` (Step 9에서 초기 1회 동기화 안내 참고) |
     | `KAKAO_CLIENT_ID` / `KAKAO_CLIENT_SECRET` | 카카오 개발자 콘솔 값 |
     | `KAKAO_REDIRECT_URI` | `https://yakieum.ttagyulab.com/auth/callback/kakao` |
     | `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | Google Cloud OAuth 값 |
     | `GOOGLE_REDIRECT_URI` | `https://yakieum.ttagyulab.com/auth/callback/google` |
     | `PASSWORD_RESET_URL_BASE` | `https://yakieum.ttagyulab.com/reset-password` |
     | `PASSWORD_RESET_MAIL_ENABLED` / `PASSWORD_RESET_MAIL_FROM` / `PASSWORD_RESET_MAIL_FROM_NAME` | 운영 SMTP 실발송 시 `true` / `no-reply@ttagyulab.com` / `약이음` (Step 12 참고) |
     | `SPRING_MAIL_HOST` / `SPRING_MAIL_PORT` / `SPRING_MAIL_USERNAME` / `SPRING_MAIL_PASSWORD` | Resend 기준 `smtp.resend.com` / `587` / `resend` / Resend API Key (Step 12 참고) |
     | `STORAGE_R2_ENABLED` / `STORAGE_R2_ACCOUNT_ID` / `STORAGE_R2_ACCESS_KEY_ID` / `STORAGE_R2_SECRET_ACCESS_KEY` | Cloudflare R2 실연동 시 `true` 및 R2 API 토큰 자격증명 (Step 13 참고) |
     | `STORAGE_R2_BUCKET` / `STORAGE_R2_PUBLIC_BASE_URL` | `yakieum-media` / `https://media.ttagyulab.com` (Step 13 참고) |
     | `OCR_PROVIDER` / `OCR_API_KEY` | `gemini` 및 Gemini API 키 (미사용 시 `mock`) |
   - **팁 (Secret Manager 1개 파일로 간편 관리 — 추천)**:
     - `.env.prod` 파일 전체를 GCP **Secret Manager**의 단일 시크릿(예: `yakieum-secrets-key`)으로 저장한 뒤, Cloud Run 콘솔에서 **환경 변수로 참조하지 말고** 반드시 **볼륨으로 마운트(Mount as volume)** 하세요:
       1. Cloud Run **볼륨(Volumes)** 탭 -> **볼륨 추가** -> 유형: `보안 비밀(Secret)` -> 시크릿 `yakieum-secrets-key`, 버전 `latest` (또는 최신 버전), 경로: `.env`
       2. **컨테이너 -> 볼륨 마운트(Volume mounts)** -> 마운트 경로: **`/secrets`** (최종 파일 경로: `/secrets/.env`, `/app`에 직접 마운트하면 `app.jar`가 가려지므로 금지!)
       3. **변수 및 보안 비밀** 탭 -> 일반 환경변수로 **`SPRING_PROFILES_ACTIVE` = `prod`** 단 1개만 추가 (`DB_URL` 끝에 `&channel_binding=require`가 있다면 제거하고 `?sslmode=require`만 남기세요)
3. 하단 **만들기(Create)** 클릭.

---

## Step 6. GitHub Secrets 등록 및 첫 자동 배포

1. GitHub 백엔드 저장소 (`NewplayerKOR/yakieum-be`) -> **Settings** -> **Secrets and variables** -> **Actions** -> **New repository secret**:
   - `GCP_PROJECT_ID`: Step 3에서 메모한 GCP 프로젝트 ID (예: `yakieum-prod-123456`)
   - `GCP_SA_KEY`: Step 4-3에서 다운로드한 JSON 파일 **전체 내용** 복사·붙여넣기
   - `DEPLOY_HEALTH_BASE_URL` (선택): 도메인 연결 전에는 비워두면 Cloud Run 기본 URL로 자동 검증하며, Step 7 완료 후 `https://yakieum-api.ttagyulab.com`으로 설정
2. 배포 브랜치를 `main`에 머지하거나, GitHub 저장소 **Actions** 탭 -> **Deploy Backend to GCP Cloud Run** -> **Run workflow** 클릭.
3. 약 3~5분 후 `Health check passed!` 로그가 뜨면 1차 백엔드 배포 성공입니다!
   - Cloud Run 콘솔에서 발급된 기본 URL(`https://yakieum-back-xxxx-du.a.run.app/api/health`)을 브라우저로 열어 `200 OK`를 확인합니다.

---

## Step 7. 커스텀 도메인 연결 (`ttagyulab.com`)

### 7-1. 백엔드 도메인 (`yakieum-api.ttagyulab.com`) -> GCP Cloud Run
1. GCP 콘솔 -> **Cloud Run** -> 상단 **도메인 매핑 관리(Manage custom domains)** -> **매핑 추가(Add mapping)**:
   - **서비스 선택**: `yakieum-back`
   - **도메인 선택**: **새 도메인 확인(Verify a new domain)** -> `ttagyulab.com` 입력
   - Google Search Console(Webmaster Central)이 열리면 안내되는 **TXT 레코드**를 `ttagyulab.com` DNS 관리 페이지(가비아/Cloudflare/도메인 구매처)에 추가 후 **확인(Verify)** 클릭.
   - 소유권 확인 완료 후 하위 도메인에 **`yakieum-api`** 입력 -> `yakieum-api.ttagyulab.com` 매핑 생성.
2. Cloud Run이 표시하는 **DNS 레코드**(보통 `CNAME` `yakieum-api` -> `ghs.googlehosted.com.`)를 `ttagyulab.com` DNS에 추가합니다.
   - Cloudflare DNS 사용 시: Cloud Run SSL 인증서가 최초 발급되는 동안은 프록시 구름을 **회색(DNS only)** 으로 두어야 Google 관리형 SSL이 정상 발급됩니다.
3. 약 10~30분 후 Cloud Run 도메인 매핑 상태에 **녹색 체크(인증서 활성)** 가 표시되면 `https://yakieum-api.ttagyulab.com/api/health` 접속을 확인합니다.

### 7-2. 프론트엔드 도메인 (`yakieum.ttagyulab.com`) -> Vercel
1. Vercel 프로젝트 -> **Settings** -> **Domains** -> `yakieum.ttagyulab.com` 추가.
2. Vercel이 안내하는 **CNAME 레코드**(`yakieum` -> `cname.vercel-dns.com.`)를 `ttagyulab.com` DNS에 추가합니다.
3. Vercel 프로젝트 **Environment Variables**에 백엔드 API 주소(`https://yakieum-api.ttagyulab.com`)를 등록하고 재배포합니다.

---

## Step 8. 외부 서비스 운영 Redirect URI 등록

1. **Kakao Developers** ([https://developers.kakao.com](https://developers.kakao.com)):
   - 내 애플리케이션 -> **카카오 로그인** -> **Redirect URI** 추가:
     - `https://yakieum.ttagyulab.com/auth/callback/kakao`
   - **플랫폼** -> Web 사이트 도메인 추가:
     - `https://yakieum.ttagyulab.com`
2. **Google Cloud Console (OAuth2 클라이언트)**:
   - **API 및 서비스** -> **사용자 인증 정보** -> OAuth 2.0 클라이언트 ID 편집:
     - 승인된 자바스크립트 원본: `https://yakieum.ttagyulab.com`
     - 승인된 리디렉션 URI: `https://yakieum.ttagyulab.com/auth/callback/google`

---

## Step 9. 식약처 낱알 카탈로그(약 25,500건) Neon DB 최초 1회 적재

Cloud Run은 요청이 없을 때 CPU를 절전(throttling)하므로, 최초 1회 약 25,500건의 낱알 데이터를 Neon DB에 적재할 때는 **로컬 PC에서 Neon DB를 바라보고 1회만 동기화**하는 방식이 가장 빠르고(약 20~40초) 안전합니다.

1. 로컬 `back` 프로젝트에서 아래 PowerShell 명령으로 Neon DB에 직접 1회 기동하여 동기화(실제 값은 본인 Neon/Upstash/식약처 값 사용):
   ```powershell
   $env:JAVA_HOME = "<JDK_25_HOME>"
   java -jar build\libs\yakieum-back-0.0.1-SNAPSHOT.jar `
     --spring.profiles.active=prod `
     --server.port=18099 `
     --spring.datasource.url="jdbc:postgresql://<NEON_HOST>/neondb?sslmode=require" `
     --spring.datasource.username="<NEON_USER>" `
     --spring.datasource.password="<NEON_PASSWORD>" `
     --spring.data.redis.host="<UPSTASH_HOST>" `
     --spring.data.redis.port=6379 `
     --spring.data.redis.password="<UPSTASH_PASSWORD>" `
     --spring.data.redis.ssl.enabled=true `
     --mfds.pill-identification.enabled=true `
     --mfds.pill-identification.sync-on-startup=true `
     --mfds.easy-drug.service-key="<MFDS_KEY>" `
     --yakieum.scheduling.enabled=false
   ```
2. 콘솔 로그에 `낱알식별 카탈로그 동기화 완료` (약 25,500건) 메시지가 출력되면 `Ctrl+C`로 로컬 프로세스를 종료합니다.
   - **실측 용량 참고 (무료 티어 안전)**: 25,502건 적재 시 Neon PostgreSQL 사용량은 테이블 약 8.1 MB + 인덱스 9종(`pg_trgm` GIN 포함) 약 12 MB = **약 20 MB**(전체 DB 약 29 MB, 무료 500 MB의 ~5.8%)이며, **Upstash Redis에는 카탈로그 원본이 저장되지 않습니다**(검색 결과 페이지만 6시간 TTL 캐싱).
3. 이후 Cloud Run에서는 `MFDS_PILL_ID_SYNC_ON_STARTUP=false` 상태로 유지하므로 Cold Start 지연 없이 Neon DB에서 즉시 낱알 검색이 동작합니다.

---

## Step 10. 배포 완료 후 최종 검증 체크리스트

인프라 구축과 첫 배포가 끝나면 아래 5가지를 확인하세요:

1. **기본 헬스체크**: `https://yakieum-api.ttagyulab.com/api/health` -> `200 OK` (`"service": "yakieum-back"`)
2. **Actuator 헬스**: `https://yakieum-api.ttagyulab.com/actuator/health` -> `{"status":"UP"}` (상세 정보 미노출)
3. **Actuator 보안 차단**: `https://yakieum-api.ttagyulab.com/actuator/prometheus` -> 미인증 **`401 Unauthorized`**, 인증 외부 **`403 Forbidden`**
4. **프론트엔드 연동**: `https://yakieum.ttagyulab.com`에서 로그인·회원가입·새로고침(Refresh Cookie `Secure`/`HttpOnly` 유지)·약 검색·낱알 식별 동작 확인
5. **GCP 결제 대시보드**: 24시간 뒤 요금 `$0` 유지 및 Artifact Registry 이미지 수 `<= 2` 확인

---

## Step 11. 서버리스 복약 알림 스케줄러 구성 (GCP Cloud Scheduler 무료 3 Job + Redis Smart Gate)

Cloud Run(`--min-instances 0`, 요청 처리 중에만 CPU 할당)과 `SCHEDULING_ENABLED=false` 정책을 유지하면서 정시·스누즈·미복용·소진 임박 복약 알림을 무료(`$0`)로 안정 구동하기 위해 **GCP Cloud Scheduler 무료 3 Job**과 **Upstash Redis Smart Gate**를 연결합니다.

### 11-1. Cloud Scheduler API 활성화 및 시크릿 등록
1. GCP 콘솔 -> **API 및 서비스(APIs & Services)** -> **라이브러리** -> **Cloud Scheduler API** 검색 후 **사용(Enable)** 클릭.
2. 강력한 32바이트 이상 랜덤 `SCHEDULER_TRIGGER_SECRET` 값을 생성합니다(실제 생성 값은 절대 Git에 기록 금지):
   ```powershell
   [Convert]::ToBase64String((1..36 | ForEach-Object { Get-Random -Max 256 })) -replace '[+/=]', ''
   ```
3. Cloud Run 비밀 볼륨(`/secrets/.env`, Secret Manager `yakieum-secrets-key` 새 버전) 또는 Cloud Run 환경변수에 아래 항목을 반영하고 새 리비전을 배포합니다:
   - `SCHEDULING_ENABLED=false`
   - `SCHEDULER_TRIGGER_SECRET=<생성한 시크릿 값>`
   - `SCHEDULER_DUE_CACHE_ENABLED=true`
   - `VAPID_ENABLED=true`
   - `VAPID_PUBLIC_KEY=<VAPID 공개키>`
   - `VAPID_PRIVATE_KEY=<VAPID 개인키>`
   - `VAPID_SUBJECT=mailto:admin@ttagyulab.com`
   - `VAPID_AWAIT_DISPATCH_TIMEOUT_MS=8000`

### 11-2. GCP Cloud Scheduler 무료 3 Job 생성 (`asia-northeast1`, `Asia/Seoul`)
GCP Cloud Scheduler는 결제 계정당 **월 3개 Job까지 영구 무료**입니다. 좌측 메뉴 -> **Cloud Scheduler** -> **작업 만들기(Create job)** 에서 아래 3개 Job을 정확히 생성합니다.

| Job 이름 | 빈도 (Cron) | 시간대 | 대상 URL (`HTTP POST`) | 필수 헤더 |
| :--- | :--- | :--- | :--- | :--- |
| `yakieum-scheduler-tick` | `* * * * *` | `Asia/Seoul` | `https://yakieum-api.ttagyulab.com/api/internal/scheduler/tick` | `X-Scheduler-Secret: <SCHEDULER_TRIGGER_SECRET>` |
| `yakieum-scheduler-daily-maintenance` | `1 0 * * *` | `Asia/Seoul` | `https://yakieum-api.ttagyulab.com/api/internal/scheduler/daily-maintenance` | `X-Scheduler-Secret: <SCHEDULER_TRIGGER_SECRET>` |
| `yakieum-scheduler-low-stock` | `0 9 * * *` | `Asia/Seoul` | `https://yakieum-api.ttagyulab.com/api/internal/scheduler/low-stock` | `X-Scheduler-Secret: <SCHEDULER_TRIGGER_SECRET>` |

- **공통 세부 옵션**:
  - **리전**: `asia-northeast1 (도쿄)`
  - **대상 유형**: `HTTP` / **HTTP 메서드**: `POST` / **Auth 헤더**: `없음` (커스텀 `X-Scheduler-Secret` 헤더 사용)
  - **시도 기한(Attempt deadline)**: `tick`은 `30초`, `daily-maintenance`·`low-stock`은 `60초`
  - **재시도 횟수(Max retry attempts)**: `tick`은 `0`(다음 1분 주기에 자동 재시도), 일일 Job 2종은 `2`
- **무료 티어 안전성 근거**:
  - **GCP Cloud Scheduler**: 총 3 Job (무료 한도 3 Job 내 `$0`).
  - **Upstash Redis**: 매 1분 Smart Gate `GET` 1회 = 월 약 `43,200` 커맨드 (무료 월 `500,000` 커맨드의 ~8.6%).
  - **Neon PostgreSQL**: 예정 도래 시각 전 유휴 `tick`은 DB 커넥션을 열지 않고 즉시 `skipped: true`를 반환하므로 5분 무활동 자동 절전(Scale-to-Zero)이 정상 유지됩니다.
  - **절전 무력화 주의 (`SCHEDULING_ENABLED=false` 필수)**: Cloud Scheduler의 1분 `/tick`이 Cloud Run 컨테이너를 Warm 상태로 유지하므로, 비밀 볼륨(`/secrets/.env`)에 `SCHEDULING_ENABLED=true`가 남아 있으면 컨테이너 내부의 `@Scheduled` 스레드(`[scheduling-*]`)가 Smart Gate를 우회해 매분 Neon DB에 직접 쿼리를 실행하며 월간 100 CU-hours를 약 16일 만에 소진시킵니다. 배포 후 아래 명령으로 내장 스케줄러 스레드 로그가 `0건`인지 반드시 확인하세요:
    ```powershell
    gcloud logging read 'resource.type="cloud_run_revision" AND resource.labels.service_name="yakieum-back" AND textPayload:"[scheduling-"' --limit=10 --format="value(timestamp,textPayload)"
    ```

### 11-3. 운영 트리거 및 실단말 알림 진단 검증
1. **시크릿 Fail-Closed 차단 검증 (`403 Forbidden`)**:
   ```powershell
   curl.exe -i -X POST "https://yakieum-api.ttagyulab.com/api/internal/scheduler/tick"
   curl.exe -i -X POST -H "X-Scheduler-Secret: invalid-secret" "https://yakieum-api.ttagyulab.com/api/internal/scheduler/tick"
   ```
   - 헤더 누락·불일치 모두 **`HTTP 403 Forbidden`** 반환을 확인합니다.
2. **Smart Gate 정상 동작 및 Zero-DB 유휴 스킵 검증 (`200 OK`)**:
   ```powershell
   curl.exe -i -X POST -H "X-Scheduler-Secret: <SCHEDULER_TRIGGER_SECRET>" "https://yakieum-api.ttagyulab.com/api/internal/scheduler/tick"
   # 직후 2회차 호출(다음 예정 알림 도래 전)
   curl.exe -i -X POST -H "X-Scheduler-Secret: <SCHEDULER_TRIGGER_SECRET>" "https://yakieum-api.ttagyulab.com/api/internal/scheduler/tick"
   ```
   - 1회차: `"skipped": false`, `"lockAcquired": true`, `"nextDueEpochSec": <다음 도래 시각>` 확인.
   - 2회차: `"skipped": true`, `"lockAcquired": false` 반환 및 즉시 응답(DB 미접속) 확인.
3. **실단말 Web Push 진단 (`POST /api/v1/notifications/test`)**:
   - `https://yakieum.ttagyulab.com` 로그인 및 알림 구독 허용 상태에서 `POST https://yakieum-api.ttagyulab.com/api/v1/notifications/test`(`Authorization: Bearer <ACCESS_TOKEN>`)를 호출해 `"vapidEnabled": true`, `"sentCount" >= 1`, `"failedCount": 0` 응답과 실제 기기 푸시 수신(`[약이음] 알림 테스트`)을 확인합니다. (분당 5회 초과 호출 시 `429 COMMON_TOO_MANY_REQUESTS` 확인)

---

## Step 12. 비밀번호 재설정·회원가입 이메일 인증(OTP) 운영 SMTP 구성 (Resend + Cloudflare DNS, Brevo/Gmail 호환)

운영 환경에서 `POST /api/v1/auth/password-reset/request` 및 **Phase 20 회원가입 사전 6자리 이메일 인증코드 발송(`POST /api/v1/auth/signup/email-verification/request`)** 호출 시 실제 이메일(UTF-8 HTML + Plain-Text 멀티파트, 표시명 `약이음 <no-reply@ttagyulab.com>`)을 발송하려면 트랜잭션 SMTP 제공자를 연결합니다. `yakieum-back`은 표준 `spring.mail.*` 프로퍼티만 사용하므로 **Resend(권장)** 외에도 **Brevo** 또는 **Gmail 앱 비밀번호**로 환경변수만 교체해 즉시 전환할 수 있으며, 회원가입 이메일 인증은 별도 SMTP 시크릿을 중복 등록하지 않아도 기존 `PASSWORD_RESET_MAIL_*`·`SPRING_MAIL_*` 설정을 자동 상속해 동작합니다.

### 12-1. Resend 가입 및 도메인(`ttagyulab.com`) SPF/DKIM 인증 (무료 월 3,000통 · 일 100통)
1. [https://resend.com](https://resend.com) 접속 후 무료 계정으로 로그인합니다.
2. 좌측 메뉴 -> **Domains** -> **Add Domain**:
   - **Domain**: `ttagyulab.com`
   - **Region**: `Tokyo (ap-northeast-1)` (Cloud Run 리전과 동일)
3. Resend가 안내하는 DNS 레코드(보통 **DKIM `TXT` 1개**, **SPF `TXT`/`MX` 2개**; Cloudflare DNS 자동 연결 지원)를 `ttagyulab.com` Cloudflare DNS에 추가합니다.
   - **중요**: 메일 인증 레코드는 반드시 **DNS only(회색 구름)** 상태로 유지합니다.
   - 필요 시 발신 도메인 신뢰도 향상을 위해 `_dmarc.ttagyulab.com` `TXT` 레코드(`v=DMARC1; p=none;`)를 함께 추가합니다.
4. Resend 대시보드에서 **Verify DNS Records** 클릭 -> 상태가 **Verified**로 변경될 때까지 확인합니다(보통 1~5분).
5. 좌측 메뉴 -> **API Keys** -> **Create API Key**:
   - **Name**: `yakieum-prod-smtp`
   - **Permission**: `Sending access` (발송 전용 최소 권한)
   - **Domain**: `ttagyulab.com`
   - 발급된 API 키(`re_...` 형식)를 안전한 메모장에 복사합니다(**절대 Git 커밋 금지**).

### 12-2. 제공자별 SMTP 환경변수 비교표 (코드 수정 없이 전환 가능)

| 항목 | Resend (권장 · 월 3,000통 무료) | Brevo (일 300통 무료) | Gmail (임시 테스트용 · 일 500통) |
| :--- | :--- | :--- | :--- |
| `SPRING_MAIL_HOST` | `smtp.resend.com` | `smtp-relay.brevo.com` | `smtp.gmail.com` |
| `SPRING_MAIL_PORT` | `587` | `587` | `587` |
| `SPRING_MAIL_USERNAME` | `resend` (고정 문자열) | Brevo SMTP 로그인 이메일 | 본인 Gmail 주소 |
| `SPRING_MAIL_PASSWORD` | Resend API Key | Brevo SMTP Key | Google 2단계 인증 앱 비밀번호 |
| `PASSWORD_RESET_MAIL_FROM` | `no-reply@ttagyulab.com` | 인증된 발신 이메일 | 본인 Gmail 주소 |

### 12-3. Cloud Run 비밀 볼륨(`/secrets/.env`) 반영 및 배포
1. GCP Secret Manager `yakieum-secrets-key`의 새 버전에 아래 항목을 추가/갱신하고 Cloud Run 새 리비전을 배포합니다:
   ```properties
   PASSWORD_RESET_MAIL_ENABLED=true
   PASSWORD_RESET_TOKEN_TTL_MINUTES=15
   PASSWORD_RESET_URL_BASE=https://yakieum.ttagyulab.com/reset-password
   PASSWORD_RESET_MAIL_FROM=no-reply@ttagyulab.com
   # PASSWORD_RESET_MAIL_FROM_NAME은 생략 시 application.yaml의 UTF-8 기본값("약이음")이 자동 적용됨
   # 커스텀 한글 표시명이 필요하면 ISO-8859-1 깨짐 방지를 위해 \uXXXX 이스케이프 사용 (예: \uC57D\uC774\uC74C)
   SPRING_MAIL_HOST=smtp.resend.com
   SPRING_MAIL_PORT=587
   SPRING_MAIL_USERNAME=resend
   SPRING_MAIL_PASSWORD=<Resend API Key>
   SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=true
   SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true
   SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED=true
   SPRING_MAIL_SMTP_CONNECTION_TIMEOUT_MS=5000
   SPRING_MAIL_SMTP_TIMEOUT_MS=5000
   SPRING_MAIL_SMTP_WRITE_TIMEOUT_MS=5000
   ```
   - **한글 발신자 표시명(`ISO-8859-1`) 주의**: Spring Boot의 `PropertiesPropertySourceLoader`는 `/secrets/.env[.properties]`를 `ISO-8859-1`로 디코딩하므로, `/secrets/.env`에 한글(`PASSWORD_RESET_MAIL_FROM_NAME=약이음`)을 직접 기록하면 발신자명이 깨집니다. 기본값 `"약이음"`을 사용할 때는 해당 키를 **생략**(`application.yaml`의 UTF-8 기본값 자동 적용)하고, 별도 한글 표시명을 지정할 때는 `\uXXXX` 유니코드 이스케이프(예: `\uC57D\uC774\uC74C`)를 사용하세요.
   - `application.yaml`은 `management.health.mail.enabled=false`를 기본값으로 유지하므로 SMTP 일시 지연 시에도 `/actuator/health` Liveness/Readiness가 불필요하게 `DOWN`으로 뒤집히지 않습니다.
   - `PASSWORD_RESET_MAIL_ENABLED=true` 기동 시 `SPRING_MAIL_HOST` 또는 발신 주소가 누락되면 애플리케이션이 Fail-Fast(`IllegalStateException`)로 기동을 차단합니다.
   - **회원가입 이메일 인증(Phase 20) 자동 연동**: `prod` 프로파일에서는 `SIGNUP_EMAIL_VERIFICATION_REQUIRED=true`가 기본 활성화되며, `EMAIL_VERIFICATION_MAIL_ENABLED`·`EMAIL_VERIFICATION_MAIL_FROM`·`EMAIL_VERIFICATION_MAIL_FROM_NAME`을 생략하면 상단 `PASSWORD_RESET_MAIL_*` 값을 자동 상속합니다(별도 발신 주소나 표시명을 분리할 때만 선택 오버라이드하며, 한글 표시명은 동일하게 `\uXXXX` 이스케이프 사용).

### 12-4. 운영 비밀번호 재설정 및 회원가입 이메일 인증(OTP) E2E 실발송 검증
1. `https://yakieum.ttagyulab.com`에 가입된 `LOCAL` 테스트 계정으로 재설정 메일을 요청합니다:
   ```powershell
   curl.exe -i -X POST "https://yakieum-api.ttagyulab.com/api/v1/auth/password-reset/request" `
     -H "Content-Type: application/json" `
     -d '{"email":"<본인_테스트_이메일>"}'
   ```
2. `200 OK` 응답 및 실제 수신함(스팸함 포함)에서 발신자 `약이음 <no-reply@ttagyulab.com>`, 제목 `[약이음] 비밀번호 재설정 안내`, HTML 버튼 링크(`https://yakieum.ttagyulab.com/reset-password?token=...`) 도착을 확인합니다.
3. 메일 링크를 클릭해 새 비밀번호를 확정한 뒤, 동일 토큰 재사용 시 `400 AUTH_PASSWORD_RESET_TOKEN_INVALID`가 반환되고 기존 세션이 즉시 무효화되는지 확인합니다.
4. **회원가입 6자리 이메일 인증(OTP) E2E 확인**:
   ```powershell
   # 1) 미가입 테스트 이메일로 6자리 인증코드 발송 (기가입 이메일이면 409 USER_EMAIL_DUPLICATED 즉시 반환)
   curl.exe -i -X POST "https://yakieum-api.ttagyulab.com/api/v1/auth/signup/email-verification/request" `
     -H "Content-Type: application/json" `
     -d '{"email":"<신규_테스트_이메일>"}'

   # 2) 수신 메일([약이음] 회원가입 이메일 인증코드 안내)의 6자리 코드 확인 -> 1회용 verificationToken(TTL 15분) 발급
   curl.exe -i -X POST "https://yakieum-api.ttagyulab.com/api/v1/auth/signup/email-verification/confirm" `
     -H "Content-Type: application/json" `
     -d '{"email":"<신규_테스트_이메일>","code":"<수신한_6자리_코드>"}'

   # 3) 발급받은 verificationToken으로 회원가입 확정 (미전달·만료·재사용·타 이메일 불일치 시 400 AUTH_EMAIL_VERIFICATION_INVALID)
   curl.exe -i -X POST "https://yakieum-api.ttagyulab.com/api/v1/auth/signup" `
     -H "Content-Type: application/json" `
     -d '{"email":"<신규_테스트_이메일>","password":"Password123!","name":"테스터","emailVerificationToken":"<발급된_verificationToken>"}'
   ```

---

## Step 13. 프로필 이미지 오브젝트 스토리지 구성 (Cloudflare R2 + 커스텀 도메인 `media.ttagyulab.com`)

가족 프로필 아바타 사진(`POST`/`DELETE /api/v1/profiles/{profileId}/image`)은 **Cloudflare R2**(무료 티어 월 10GB · Class A 100만 회 · Class B 1,000만 회 · **Egress 송신료 `$0`**)에 저장하고, Cloudflare 커스텀 도메인(`https://media.ttagyulab.com`)을 통해 `Cache-Control: public, max-age=31536000, immutable` 정책으로 서빙합니다.

### 13-1. Cloudflare R2 버킷 생성 및 커스텀 도메인 연결
1. [https://dash.cloudflare.com](https://dash.cloudflare.com) 로그인 -> 좌측 메뉴 **R2 Object Storage** 선택.
   - 최초 1회 결제 수단 등록을 요구할 수 있으나 무료 한도(10GB 저장, 월 100만 쓰기 / 1,000만 읽기, 무제한 무료 Egress) 내에서는 요금이 청구되지 않습니다.
2. **Create bucket** 클릭:
   - **Bucket name**: `yakieum-media`
   - **Location**: **Asia-Pacific (APAC)** (또는 `Automatic`)
   - **Default Storage Class**: `Standard`
3. 생성된 `yakieum-media` 버킷 -> **Settings** 탭 -> **Public Access** -> **Custom Domains** -> **Connect Domain**:
   - **Domain name**: `media.ttagyulab.com` 입력 후 **Continue** -> **Connect Domain**.
   - `ttagyulab.com` DNS가 Cloudflare에 있으므로 R2 전용 DNS 레코드와 TLS 인증서가 자동 생성됩니다.
   - **중요**: `r2.dev` 임시 공개 URL은 비활성화(Disable) 상태로 두고, 반드시 커스텀 도메인 `https://media.ttagyulab.com`만 공개 서빙 경로로 사용합니다.
4. (선택) **CORS Policy**는 프론트엔드가 백엔드 API(`POST /api/v1/profiles/{profileId}/image`)를 통해 업로드하고 공개 이미지를 `<img src="https://media.ttagyulab.com/...">`로 로드하므로 필수 설정이 아니며, 향후 Canvas 픽셀 접근 등이 필요할 때만 `https://yakieum.ttagyulab.com` 허용 정책을 추가합니다.

### 13-2. 버킷 최소 권한 R2 API 토큰 발급
1. R2 대시보드 우측 **Account Details**에서 **Account ID**를 복사합니다(`STORAGE_R2_ACCOUNT_ID`).
2. **Manage R2 API Tokens** -> **Create API Token**:
   - **Token name**: `yakieum-media-rw`
   - **Permissions**: **Object Read & Write** (버킷 삭제/관리 권한 불필요)
   - **Specify bucket(s)**: **Apply to specific buckets only** -> **`yakieum-media`** 선택
   - **TTL**: `Forever` (또는 원하는 만료 주기)
3. 생성 직후 표시되는 2개 값을 안전한 메모장에 복사합니다(**1회만 표시되며 절대 Git 커밋 금지**):
   - **Access Key ID** -> `STORAGE_R2_ACCESS_KEY_ID`
   - **Secret Access Key** -> `STORAGE_R2_SECRET_ACCESS_KEY`

### 13-3. Cloud Run 비밀 볼륨(`/secrets/.env`) 반영 및 Flyway `V6` 적용 확인
1. GCP Secret Manager `yakieum-secrets-key`의 새 버전에 아래 항목을 추가/갱신합니다:
   ```properties
   STORAGE_R2_ENABLED=true
   STORAGE_R2_ACCOUNT_ID=<Cloudflare Account ID>
   STORAGE_R2_ACCESS_KEY_ID=<R2 Access Key ID>
   STORAGE_R2_SECRET_ACCESS_KEY=<R2 Secret Access Key>
   STORAGE_R2_BUCKET=yakieum-media
   STORAGE_R2_PUBLIC_BASE_URL=https://media.ttagyulab.com
   STORAGE_R2_CONNECT_TIMEOUT_MS=3000
   STORAGE_R2_SOCKET_TIMEOUT_MS=10000
   RATE_LIMIT_PROFILE_IMAGE_MAX_REQUESTS=10
   RATE_LIMIT_PROFILE_IMAGE_WINDOW_SECONDS=60
   ```
2. 새 이미지 배포 시 Flyway가 `V6__phase18_profile_image.sql`(`profiles.profile_image_key`, `profiles.profile_image_url`)을 자동 적용하고, Cloud Run 로그에 `Cloudflare R2 오브젝트 스토리지 클라이언트를 초기화했습니다. bucket=yakieum-media, publicBaseUrl=https://media.ttagyulab.com` 메시지가 출력되는지 확인합니다.

### 13-4. 운영 프로필 이미지 업로드·교체·삭제 실연동 검증
1. **이미지 업로드 (`POST /api/v1/profiles/{profileId}/image`)**:
   ```powershell
   curl.exe -i -X POST "https://yakieum-api.ttagyulab.com/api/v1/profiles/<PROFILE_ID>/image" `
     -H "Authorization: Bearer <ACCESS_TOKEN>" `
     -F "file=@sample-avatar.jpg;type=image/jpeg"
   ```
   - `200 OK` 및 `data.profileImageUrl`이 `https://media.ttagyulab.com/profiles/<PROFILE_ID>/<UUID>.jpg` 형태로 반환되는지 확인합니다.
2. **공개 CDN 서빙 및 캐시 헤더 확인**:
   ```powershell
   curl.exe -I "https://media.ttagyulab.com/profiles/<PROFILE_ID>/<UUID>.jpg"
   ```
   - `HTTP/2 200`, `content-type: image/jpeg`, `cache-control: public, max-age=31536000, immutable` 응답을 확인합니다.
   - `GET /api/v1/profiles`, `GET /api/v1/profiles/<PROFILE_ID>`, `GET /api/v1/dashboard/today` 응답의 `profileImageUrl`에도 동일 URL이 반영되는지 확인합니다.
3. **이미지 삭제 및 R2 정리 확인 (`DELETE /api/v1/profiles/{profileId}/image`)**:
   ```powershell
   curl.exe -i -X DELETE "https://yakieum-api.ttagyulab.com/api/v1/profiles/<PROFILE_ID>/image" `
     -H "Authorization: Bearer <ACCESS_TOKEN>"
   ```
   - `200 OK`, `data.profileImageUrl: null` 응답 및 R2 버킷에서 해당 객체가 삭제되었는지 확인합니다.
