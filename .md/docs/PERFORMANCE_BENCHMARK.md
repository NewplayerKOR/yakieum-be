# 약이음 백엔드 정량 성능 벤치마크 및 동시성·SQL 검증 리포트

- **문서 상태**: 최종 확정 (Before/After 실측 및 전체 회귀 검증 완료 — `TASK-P21-QA-01` · `TASK-P21-QA-02`)
- **측정 일자**: Before `2026-12-02` (`TASK-P21-QA-01`) / After `2026-12-04` (`TASK-P21-QA-02`)
- **대상 저장소 / 리비전**: `yakieum-back` (`main` `4787e87` 기준 Before, `TASK-P21-DEV-01`~`DEV-04` 반영 후 After, QA `src/` 무변경)
- **검증 담당**: QA / DevOps (`TASK-P21-QA-01` · `TASK-P21-QA-02`)

---

## 1. 측정 환경 및 검증 방법론

### 1.1 런타임 및 인프라 사양

| 항목 | 사양 / 설정 |
|---|---|
| OS / 실행 환경 | Windows 로컬 워크스페이스 (`c:\dev\work\yakieum\back`) |
| JDK / 애플리케이션 | GraalVM JDK 25, Spring Boot `4.1.2` (`yakieum-back-0.0.1-SNAPSHOT.jar`, Before `94.73 MB` / After `94.74 MB`), Virtual Threads 활성 |
| ORM / 마이그레이션 | Hibernate `7.4.13.Final`, Flyway `V1`~`V6` (`prod` 프로파일 `ddl-auto: validate`) |
| Database | PostgreSQL `18.7` (`postgres:18-alpine` Docker, 격리 임시 DB Before `yakieum_bench_p21` / After `yakieum_bench_p21_after`, `READ COMMITTED`) |
| Connection Pool | HikariCP `maximum-pool-size=5`, `minimum-idle=1` (운영 Cloud Run·Neon 동일; 순수 `DEV-01` 경합 분리 시 `pool=45` 병행) |
| Cache / Lock / Rate Limit | Redis `7` (`redis:7-alpine` Docker, 로컬 루프백) |
| 부하 클라이언트 / 모의 서버 | Python `3.15.2` (HTTP/1.1 Keep-Alive 스레드 로컬 풀, `ThreadingHTTPServer` 지연 모의 서버 `:19081`, Pillow) |

### 1.2 검증 범위 구분 및 왜곡 방지 원칙

- **검증 구간 구분**:
  - **로컬 실구동 DB·Redis 실측**: 낱알 식별 25,513건 검색, Smart Gate Zero-DB, 핵심 API 부하, 동시성 Lost Update, SQL 감사.
  - **실제 외부 공공데이터 적재**: Before(`TASK-P21-QA-01`)에서는 `MfdsPillIdentificationClient` 403 이슈(4.2절)로 하네스에서 식약처 `MdcinGrnIdntfcInfoService03` OpenAPI 256페이지(고유 **25,513건**, 실패 0페이지)를 적재했고, After(`TASK-P21-QA-02`)에서는 `DEV-04` 수정 후 앱 자체 `PillIdentificationSyncService` 기동 자동 동기화로 **256/256페이지(고유 25,517건, 13.14초, `HTTP 403` 0건)**를 직접 수집·적재해 측정함.
  - **지연 모의 HTTP 서버 실측**: 식약처 DUR 8종·Permit·e약은요 병렬화(`250ms`/call), HikariCP 커넥션 무점유·SWR(`800ms`/call).
  - **운영 미실행 범위**: 실제 GCP Cloud Run·Neon PostgreSQL·Upstash Redis·외부 Resend SMTP/VAPID 운영 망 실측은 본 로컬 벤치마크 범위 외이며, 월 43,200회 절전 수치는 실측 Zero-DB 틱 근거를 바탕으로 한 환산치로 명시함.
- **측정 왜곡 방지**:
  - 레이턴시(`p50`/`p95`/`p99`)·RPS 본 측정은 `INFO` 로그 레벨(`format_sql=false`)에서 워밍업 후 반복 수행함.
  - SQL 발행 건수 감사는 별도 `logging.level.org.hibernate.SQL=DEBUG` 세션으로 분리하고, `pg_stat_database` 조회는 `postgres` 유지보수 DB로 연결해 대상 DB(`yakieum_bench_p21`)의 `xact_commit` 스냅샷 노이즈를 `0`으로 격리함.

---

## 2. 트랙 1 — 5대 아키텍처 정량 실측

### 2.1 ① 낱알 식별 25,513건 검색 (`Seq Scan` vs `pg_trgm` GIN vs Redis HIT)

- **데이터셋**: 실제 식약처 `MdcinGrnIdntfcInfoService03` 마스터 **25,513건** (`pill_identification_items` 테이블 `8,256 kB`, 인덱스 `14 MB`, 총 `22 MB`, `VACUUM ANALYZE` 완료).
- **대표 쿼리 3종**:
  - `Q1` (고선택도 3자+ 복합): `shape=장방형 & color=하양 & printFront=TYLENOL` → 매칭 **1건** (`타이레놀정500밀리그램`)
  - `Q2` (중선택도 3자+ 페이징): `shape=원형 & color=하양 & printFront=SCD` → 매칭 **34건** (20건 초과로 페이징 `COUNT` SQL #3 발행)
  - `Q3` (저선택도 2자 한글): `shape=원형 & color=노랑` → 매칭 **2,120건**

#### SQL `EXPLAIN (ANALYZE, BUFFERS)` 비교 (5회 반복 중앙값)

| 쿼리 | `Seq Scan` 강제 실행시간 | `Seq Scan` 버퍼 (`shared hit`) | `Seq Scan` 제거 행 | 인덱스 활성 실행시간 | 인덱스 활성 버퍼 (`shared hit`) | 인덱스 스캔 노드 | 단축 배수 |
|---|---:|---:|---:|---:|---:|---|---:|
| `Q1` (`TYLENOL`, 1건) | `6.206 ms` | `1,035` | `25,512` | **`0.611 ms`** | **`20`** (`-98.1%`) | `BitmapAnd` (`drug_shape`+`print_front` GIN) → `Bitmap Heap Scan` | **10.16×** (`-90.2%`) |
| `Q2` (`SCD`, 34건) | `6.981 ms` | `1,035` | `25,479` | **`0.491 ms`** | **`73`** (`-92.9%`) | `Bitmap Index Scan` (`print_front` GIN) → `Bitmap Heap Scan` | **14.22×** (`-93.0%`) |
| `Q3` (`원형+노랑`, 2,120건) | `7.537 ms` | `1,035` | `23,393` | **`0.879 ms`** | **`367`** (`-64.5%`) | `Index Scan` (`idx_pill_id_items_item_name`) + `Incremental Sort` | **8.57×** (`-88.3%`) |

> **참고 (`Q3` 2자 한글 조건)**: `pg_trgm`은 3-gram 기반이므로 2글자 패턴(`원형`, `노랑`)에서 GIN 대신 `ORDER BY item_name LIMIT 20`에 최적화된 B-Tree 인덱스(`idx_pill_id_items_item_name`)가 조기 종료로 동작함. 다만 HTTP 캐시 미스 전체 응답은 페이징 `COUNT` 쿼리가 2,120건을 집계해야 하므로 `p50=32.18ms`가 소요됨.

#### End-to-End HTTP 레이턴시 3-Way 비교 (`GET /api/v1/drugs/identify`, 에러율 `0%`)

| 쿼리 | 측정 모드 | 반복 수 (워밍업) | `p50` | `p95` | `p99` | 비고 |
|---|---|---:|---:|---:|---:|---|
| `Q1` (1건) | `Seq Scan` (GIN 5종 일시 제거, 캐시 미스) | 100 (10) | `13.49 ms` | `14.38 ms` | `16.17 ms` | 풀스캔 + DEV-02 `SELECT count(*)` 포함 |
| `Q1` (1건) | `pg_trgm` GIN ON (캐시 미스) | 100 (10) | `12.10 ms` | `14.08 ms` | `15.37 ms` | GIN 활성(단, DEV-02 `SELECT count(*)` 잔존) |
| `Q1` (1건) | **Redis HIT** (6시간 Fail-Open 캐시) | 200 (20) | **`1.74 ms`** | **`2.14 ms`** | **`2.35 ms`** | **524.07 RPS**, `pg_xact_commit_delta=0`, SQL `0건` |
| `Q2` (34건) | `Seq Scan` (GIN 5종 일시 제거, 캐시 미스) | 100 (10) | `20.39 ms` | `22.46 ms` | `24.23 ms` | 데이터+필터카운트 모두 풀스캔 |
| `Q2` (34건) | `pg_trgm` GIN ON (캐시 미스) | 100 (10) | `14.96 ms` | `17.45 ms` | `21.20 ms` | Seq Scan 대비 `p50` `-26.6%` (DEV-02 제거 시 추가 개선 예상) |
| `Q2` (34건) | **Redis HIT** (6시간 Fail-Open 캐시) | 200 (20) | **`1.76 ms`** | **`2.14 ms`** | **`2.50 ms`** | **538.72 RPS**, `Seq Scan p95` 대비 **10.50× 단축**, DB `0`건 |
| `Q3` (2,120건) | `pg_trgm` GIN ON (캐시 미스) | 100 (10) | `32.18 ms` | `35.08 ms` | `36.31 ms` | 2자 저선택도 + 필터 `COUNT` 포함 |

#### 주요 `EXPLAIN (ANALYZE, BUFFERS)` 원문 발췌 (`Q2` `SCD`)

```text
-- GIN ON (0.475 ms, shared hit=73)
Limit  (cost=650.06..650.11 rows=20 width=224) (actual time=0.440..0.442 rows=20.00 loops=1)
  Buffers: shared hit=73
  -> Sort (Sort Method: top-N heapsort Memory: 34kB)
     -> Bitmap Heap Scan on pill_identification_items (actual time=0.069..0.380 rows=34.00 loops=1)
          Recheck Cond: (lower((print_front)::text) ~~ '%scd%'::text)
          Rows Removed by Filter: 77
          -> Bitmap Index Scan on idx_pill_id_items_print_front_lower_trgm (actual time=0.052..0.052 rows=111.00 loops=1)
Planning Time: 1.598 ms / Execution Time: 0.475 ms (5회 중앙값 0.491 ms)

-- Seq Scan 강제 (6.894 ms, shared hit=1035)
Limit  (actual time=6.849..6.851 rows=20.00 loops=1)
  Buffers: shared hit=1035
  -> Sort (Sort Method: top-N heapsort Memory: 34kB)
     -> Seq Scan on pill_identification_items (actual time=0.014..6.762 rows=34.00 loops=1)
          Rows Removed by Filter: 25479
          Buffers: shared hit=1032
Planning Time: 1.611 ms / Execution Time: 6.894 ms (5회 중앙값 6.981 ms)
```

---

### 2.2 ② 식약처 DUR 8종 Virtual Threads 병렬화 · `HikariCP(pool=5)` 커넥션 무점유 · SWR 즉시 응답

#### ②-A. DUR 8종 Virtual Threads 병렬화 vs 순차 호출 대조 (모의 서버 지연 `250ms`/call)

| 시나리오 | 외부 HTTP 호출 수 | 반복 (워밍업) | `p50` | `p95` | `p99` | 모의 서버 최대 동시성 | 순차 대비 단축 |
|---|---:|---:|---:|---:|---:|---:|---:|
| 순차 8종 DUR 호출 (대조군) | 8회 직렬 | 10 (2) | `2,006.10 ms` | `2,006.50 ms` | `2,006.55 ms` | `1` | 기준 (`1.00×`) |
| Tier 3 `GET /api/v1/drugs/{itemSeq}` | **10회 병렬** (Permit+Easy+DUR 8종) | 20 (5) | **`274.15 ms`** | **`276.11 ms`** | **`276.56 ms`** | **`10`** | **7.32×** (`-86.3%`) |
| Tier 2 `POST .../medications/dur-check` | **9회 병렬** (PermitList+DUR 8종) | 20 (3) | **`271.96 ms`** | **`273.84 ms`** | **`274.26 ms`** | **`9`** | **7.38×** (`-86.4%`) |

- 모의 서버 도달 타임스탬프 검증: 단일 요청 내 DUR 8종 HTTP 호출 시작 시각 편차 **`p50 = 0.53 ms` (최대 `0.66 ms`)**로 완전 동시 발사 입증.

#### ②-B. `HikariCP(pool=5)` 외부 I/O 커넥션 점유 `0ms` 검증 (모의 서버 지연 `800ms`/call)

- **조건**: `DB_POOL_MAX_SIZE=5`에서 미캐시 `GET /api/v1/drugs/{itemSeq}` **10건 동시 발사**(풀 크기의 2배, 총 **100개 동시 외부 HTTP I/O**). 발사 `+120ms` 이후 외부 I/O 대기 한복판에 일반 DB 조회 API(`GET /api/v1/profiles`) 20회 병행 호출.
- **실측 결과**:
  - 10건 외부 요청 전체 벽시계 시간: **`966.04 ms`** (`p50=873.88ms`, `p95=880.55ms`, 10/10 `200 OK`, `mock_max_inflight=100`). 외부 I/O 중 DB 커넥션을 점유했다면 풀(5) 고갈로 최소 `1,600ms+` 이상 직렬화됨.
  - 외부 I/O 한복판 병행 호출한 일반 DB API(`GET /api/v1/profiles`, 20회): **`p50=8.64 ms`, `p95=11.16 ms`** (블로킹 `0`건).
  - Prometheus HikariCP 메트릭(`50ms` 간격 12회 샘플링): `hikaricp_connections_pending` 최댓값 **`0`**, `hikaricp_connections_active` 최댓값 **`0`**(샘플링에 잡히지 않을 만큼 짧은 점유), 구간 내 커넥션 취득 60회 평균 점유 시간 **`4.00 ms`** (`800ms` 외부 I/O 중 DB 커넥션 점유 `0ms` 실증).

#### ②-C. SWR (Stale-While-Revalidate) 즉시 응답 및 중복 갱신 방지 (모의 서버 지연 `800ms`/call)

- **조건**: Tier 3 완결 캐시 21건의 `last_synced_at`을 `NOW() - 200시간`으로 만료 후 `800ms` 지연 모의 서버 기동 상태에서 조회.
- **실측 결과**:
  - 만료 품목 20건 순차 조회: **`p50=7.27 ms`, `p95=10.07 ms`, `p99=11.03 ms`** (`800ms` 외부 지연 대비 **110× 단축, `-99.1%`**).
  - 동일 만료 품목 1건에 5스레드 동시 조회: 5건 모두 즉시 응답(`p50=11.62ms`, `p95=12.05ms`), Prometheus `yakieum_drug_swr_requests_total` 증분 **`triggered=1`, `deduplicated=4`, `completed=1`**, 2초 후 DB `drug_caches`·`drug_dur_caches` `last_synced_at` 최신 시각 자동 갱신 확인.
  - 추가 관측: 만료 품목 20건 연속 조회 시 `DRUG_SWR_MAX_CONCURRENCY=8` 세마포어가 백그라운드 동시 갱신을 8건으로 제한하고 초과분은 자동 Load Shedding 처리함.

---

### 2.3 ③ Upstash Redis Smart Gate(Zero-DB) 유휴 틱 SQL `0건` · 월 43,200회 절전 환산

- **조건**: `SCHEDULING_ENABLED=false`, `SCHEDULER_DUE_CACHE_ENABLED=true`, `X-Scheduler-Secret` 인가, 미래(+4시간) 예정 `PENDING` `IntakeLog` 1건 존재 상태.

| 비교 항목 | Cold Tick (캐시 미스 1회) | **Smart Gate ON (유휴 100틱)** | Smart Gate 우회 대조군 (DB 50틱) |
|---|---:|---:|---:|
| 응답 `skipped` | `false` (`nextDueEpochSec` 캐싱) | **`true` (100/100)** | `false` (50/50) |
| 응답 지연 (`p50` / `p95` / `p99`) | `48.45 ms` | **`1.25 ms` / `1.59 ms` / `2.56 ms`** (`753.05 RPS`) | `13.76 ms` / `17.00 ms` / `17.70 ms` |
| Hibernate SQL (`DEBUG` 감사) | `6건` / 틱 | **`0건` (100틱 합계)** | `6건` / 틱 (`300건` / 50틱) |
| HikariCP acquire 증분 | `3건` | **`0건`** | `150건` (`3건` / 틱) |
| PostgreSQL `pg_stat_database` 증분 | — | **`xact=0`, `blks_hit=0`, `tup_returned=0`** | `xact=126`, `blks_hit=1,084`, `tup_returned=586` |

- **레이턴시 절감**: `p50` 기준 **`13.76 ms → 1.25 ms` (11.01× 단축, `-90.9%`)**.
- **`AFTER_COMMIT` 무효화 검증**: 복약 체크 직전 Redis `EXISTS yakieum:scheduler:next-due-epoch-sec = 1` → 체크 직후 **`0`** (즉시 무효화).
- **월 43,200회 절전 환산 (산출 근거)**:
  - GCP Cloud Scheduler 1분 주기 트리거: `60회/시간 × 24시간/일 × 30일 = 43,200 틱/월`.
  - 완전 유휴 구간: 최대 **43,200회/월** DB 쿼리 및 Neon PostgreSQL 깨움 차단(유휴 5분 자동 Scale-to-Zero 유지).
  - 예시 활성 시나리오(1일 3회 정시 복약 알림 = 월 90회 도래 틱): `43,110 / 43,200` (**99.79%** 유휴 틱 Zero-DB 차단).

---

### 2.4 ④ `ProfileImageProcessor` 고해상도 이미지 용량·EXIF 절감률

- **테스트 입력**: 실제 카메라 사진급 엔트로피(그래디언트 + 미세 노이즈 + 도형, `seed=20261202`)를 가진 4종 이미지, 각 워밍업 10회 + 본 측정 50회(Java 25 직접 실행) 및 HTTP `POST /api/v1/profiles/{id}/image` E2E 업로드 교차 검증.

| 입력 파일 | 원본 해상도 → 출력 해상도 | 원본 용량 → 출력 용량 | 용량 절감률 | 출력 포맷 / 알파 | EXIF·GPS 제거 | 처리 지연 (`p50` / `p95` / `p99`) | HTTP E2E 바이트 일치 |
|---|---|---|---:|---|---|---:|---|
| `photo_4032x3024_exif.jpg` | `4032×3024` → `512×384` | `4,007,412 B` → `66,797 B` | **`-98.33%`** | `image/jpeg` / — | APP1·GPS **완전 제거** (`0건`) | `117.89` / `123.01` / `128.87 ms` | 일치 (`66,797 B`) |
| `photo_2048x1536_exif.jpg` | `2048×1536` → `512×384` | `1,691,007 B` → `66,976 B` | **`-96.04%`** | `image/jpeg` / — | APP1·GPS **완전 제거** (`0건`) | `46.45` / `48.07` / `48.58 ms` | 일치 (`66,976 B`) |
| `opaque_1920x1080.png` | `1920×1080` → `512×288` | `5,104,668 B` → `56,867 B` | **`-98.89%`** | `image/jpeg` / — | 메타데이터 **완전 제거** | `81.25` / `86.29` / `88.14 ms` | 일치 (`56,867 B`) |
| `alpha_1600x1200.png` | `1280×960` → `512×384` | `3,683,759 B` → `745,050 B` | **`-79.77%`** | `image/png` / **보존** | `Exif`/텍스트 **0건** *(PNG IDAT 재인코딩)* | `93.72` / `97.72` / `99.52 ms` | 일치 (`745,050 B`) |

---

### 2.5 ⑤ 핵심 API 경량 부하 (`dashboard`, `identify`, `batch-status` vs 단건 10회, IP Rate Limit `429`)

#### 핵심 읽기 API 부하 실측 (에러율 `0%`)

| 엔드포인트 / 조건 | 동시성 | 요청 수 | `p50` | `p95` | `p99` | RPS | 요청당 SQL |
|---|---:|---:|---:|---:|---:|---:|---:|
| `GET /api/v1/dashboard/today` (4프로필 통합) | `C=1` | 100 | `12.91 ms` | `16.47 ms` | `18.39 ms` | `76.07` | `7건` |
| `GET /api/v1/dashboard/today` (4프로필 통합) | `C=10` | 200 | `23.44 ms` | `50.31 ms` | `80.02 ms` | **`355.34`** | `7건` |
| `GET /api/v1/drugs/identify` (25,513건, Redis HIT) | `C=10` | 200 | **`3.62 ms`** | **`5.84 ms`** | **`7.49 ms`** | **`2,473.85`** | **`0건`** |
| `GET /api/v1/drugs/identify` (25,513건, Cache MISS) | `C=10` | 50 | `17.26 ms` | `50.32 ms` | `50.62 ms` | `395.72` | `3건` (Before) |

#### `PATCH .../batch-status` (10건 일괄) vs 단건 `PATCH .../status` 10회 순차 (워밍업 5 + 본 측정 30사이클)

| 비교 지표 (10건 복약 완료 1사이클 기준) | 단건 `status` 10회 순차 | **`batch-status` 1회 일괄** | 개선 효과 |
|---|---:|---:|---:|
| 소요 시간 `p50` / `p95` / `p99` | `142.85` / `169.37` / `179.52 ms` | **`19.40` / `25.27` / `29.06 ms`** | **`p50` 7.36× (`-86.4%`)**, `p95` 6.70× |
| HTTP 왕복 횟수 | `10회` | **`1회`** | **`-90.0%`** |
| Hibernate SQL 발행 건수 | `100건` | **`28건`** | **`-72.0%`** |
| 보호자 알림 (`CAREGIVER_TAKEN_ALERT`) | `10건` (개별 폭탄) | **`1건`** (그룹 묶음) | **`-90.0%`** |

#### IP Rate Limit `429` 실측 (`RedisRateLimiter`)

| 대상 엔드포인트 (한도) | 요청 패턴 (격리 `X-Forwarded-For` IP) | 허용 건수 | `429` 차단 건수 | `429` 응답 지연 (`p50` / `p95`) | 응답 계약 확인 |
|---|---|---:|---:|---:|---|
| `POST /api/v1/auth/login` (`20/분`) | 순차 30회 | `20` | **`10`** | **`1.38 ms` / `4.70 ms`** | `COMMON_TOO_MANY_REQUESTS`, `X-RateLimit-Limit: 20`, `Remaining: 0`, `Retry-After: 59` |
| `POST /api/v1/auth/login` (`20/분`) | **동시 30스레드 버스트** | `20` | **`10`** | `7.24 ms` / `20.07 ms` | Redis `INCR` 원자 카운팅 오차 `0`건 |
| `POST /api/v1/auth/signup/email-verification/request` (`5/분`) | 순차 10회 | `5` | **`5`** | **`1.38 ms` / `1.62 ms`** | 정확히 6회차부터 `429` 차단 |

---

## 3. 트랙 2 — 결함·병목 Before vs After 정량 검증

### 3.1 `TASK-P21-DEV-01` — 동시 복약 체크 중복 전이 · Lost Update · 중복 알림 (Before vs After)

- **측정 조건**: PostgreSQL 18 `READ COMMITTED`, `Medication` 초기 잔여 수량 `100.00` (`dosageAmount=1.00`), 보호자(`CAREGIVER_EDITOR`, `receiveMissedAlert=true`) JWT로 `threading.Barrier` 동시 출발 × 각 5라운드. 순수 동시성 경합 분리를 위해 `DB_POOL_MAX_SIZE=45`에서 1:1 비교 측정(`pool=5` 운영 설정 교차 검증은 4.1절 참고).
- **개선 내용 (`DEV-01`)**: Flyway 스키마 무변경 범위에서 비-JOIN 2단계 비관적 잠금(`IntakeLog.id ASC` → `Medication.id ASC`, `@Lock(LockModeType.PESSIMISTIC_WRITE)`) 및 `HibernateProxy` 무초기화 ID 추출 적용.

| 시나리오 (각 5라운드 반복, `pool=45`) | 기대 결과 | **Before 실측 (5/5 라운드 100% 결함 재현)** | **After 실측 (5/5 라운드 100% 정합성 달성)** |
|---|---|---|---|
| **A. 동일 `intakeLogId` 20스레드 동시 `PATCH .../status` `TAKEN`** | `200 OK` **1건**, `400` **19건**, `remQty=99.00`, 알림 **1건** | `200 OK` **10~16건 (평균 13.6건)**, `400` 4~10건, **알림 10~16건 (최대 15건 중복)** | **`200 OK` 1건, `400` 19건, `5xx` 0건, `remQty=99.00`(오차 `0.00`), 알림 1건(중복 `0건`)**, 평균 벽시계 `66.61 ms` |
| **B. 동일 `Medication` 상이 `IntakeLog` 10건 10스레드 동시 `TAKEN`** | `200 OK` **10건**, 최종 `remQty=90.00` (오차 `0.00`), 알림 **10건** | `200 OK` 10건, **5/5 라운드 모두 `remQty=99.00` (Lost Update 오차 `+9.00`, 차감량 90% 증발)** | **`200 OK` 10건, `5xx` 0건, `remQty=90.00` (Lost Update 오차 `0.00`), 알림 10/10건(유실 `0건`)**, 평균 벽시계 `83.67 ms` |
| **C. 동일 `logIds` 5건 20스레드 동시 `PATCH .../batch-status` `TAKEN`** *(After: 정순/역순 혼합)* | `updatedCount > 0` **1건**, `sum(updatedCount)=5`, `remQty=95.00`, 알림 **1건**, 데드락 `0` | `updatedCount > 0` **16~20건 (평균 18.4건)**, `sum(updatedCount)` **80~100 (최대 20배 중복)**, **알림 16~20건** | **`200 OK` 20건, `updatedCount > 0` 1건, `sum=5`, `remQty=95.00`(오차 `0.00`), 알림 1건(중복 `0건`), 데드락 `0건`**, 평균 벽시계 `84.35 ms` |

- **After 로그 감사 (`app_dev01_after_p45.log`)**: HikariCP 30초 타임아웃 `0건`, `deadlock detected` `0건`, `CannotCreateTransactionException` `0건`, `ERROR` 로그 **`0건`**.

### 3.2 `TASK-P21-DEV-02` — 낱알 식별 검색 캐시 미스 시 `SELECT COUNT(*)` 풀카운트 제거 (Before vs After)

- **원인 위치 및 개선 내용 (`DEV-02`)**: `PillIdentificationService`·`PillIdentificationSyncService`의 `itemRepository.count() > 0`을 제거하고 `SELECT 1 FROM pill_identification_items LIMIT 1` 기반 `existsAnyItem()`을 도입함. 검색 시 `searchLocalCatalog()`를 먼저 수행해 매칭 결과(`totalElements > 0`)가 있으면 존재 확인 쿼리 자체를 생략하고, `totalElements == 0`인 경우에만 `existsAnyItem()`으로 적재 완료 빈 결과(캐싱)와 초기 빈 카탈로그(비동기 동기화 트리거 + 폴백)를 구분함.
- **Before Hibernate `DEBUG` SQL 실측 (`Q2`: `shape=원형 & color=하양 & printFront=SCD`, 34건 매칭, 캐시 미스 1회 — 총 SQL 3회)**:
  1. **SQL #1 (불필요한 전체 풀카운트)**: `select count(*) from pill_identification_items pii1_0`
  2. **SQL #2 (페이지 데이터 조회)**: `select ... from pill_identification_items pii1_0 where ... order by pii1_0.item_name, pii1_0.item_seq offset ? rows fetch first ? rows only`
  3. **SQL #3 (페이징 필터 카운트)**: `select count(pii1_0.id) from pill_identification_items pii1_0 where ...`
  - *(참고: 결과가 `size(20)` 미만인 `Q1`(1건)에서는 Spring Data JPA가 SQL #3을 생략하지만 SQL #1 `select count(*)`는 여전히 매회 실행되어 총 SQL 2회 발생; Redis HIT 시에는 SQL `0건`.)*
- **After Hibernate `DEBUG` SQL 실측 (`app_dev02_after_sql_debug.log`, 실 식약처 25,517건 기준)**:

| 쿼리 / 시나리오 | 매칭 건수 | Before SQL 수 | **After SQL 수** | `SELECT count(*)` 풀카운트 | `SELECT 1 ... LIMIT 1` | 비고 |
|---|---:|---:|---:|---:|---:|---|
| `Q1` (`TYLENOL`, 캐시 미스) | `1건` | `2회` | **`1회`** (`-50.0%`) | **`0회`** | `0회` (생략) | 데이터 쿼리 1회로 종결 |
| `Q2` (`SCD`, 캐시 미스) | `34건` | `3회` | **`2회`** (`-33.3%`) | **`0회`** | `0회` (생략) | 데이터 + 필터 페이징 `count(id)` 2회 |
| `Q4_empty` (`NONEXISTENTZZZ999`, 캐시 미스) | `0건` | `2회` (`count(*)`) | **`2회`** (`LIMIT 1`) | **`0회`** | **`1회`** | 카탈로그 적재 확인 후 빈 결과 정상 캐싱 |
| `Q2` / `Q4_empty` **Redis HIT** | `34건` / `0건` | `0회` | **`0회`** | **`0회`** | **`0회`** | 빈 결과 포함 Redis HIT SQL `0건` 확인 |

- **단독 존재 확인 SQL `EXPLAIN (ANALYZE, BUFFERS)` (10회 중앙값)**:

| 비교 항목 | 실행 계획 | 실행 시간 (10회 중앙값) | 버퍼 (`shared hit`) | 비고 |
|---|---|---:|---:|---|
| **Before (`QA-01`, 25,513건)**: `SELECT count(*) FROM pill_identification_items` | `Index Only Scan` (25,513행 전수) | `1.650 ms` | `25` | 캐시 미스 매 요청 실행 |
| **Reference (`QA-01`, 25,513건)**: `SELECT 1 FROM pill_identification_items LIMIT 1` | `Limit` + 1행 조기 종료 | `0.025 ms` | `2` | 66.0× 단축(사전 예측) |
| **After 실측 (`QA-02`, 25,517건)**: `SELECT 1 FROM pill_identification_items LIMIT 1` | `Limit` + `Seq Scan` 1행 조기 종료 | **`0.022 ms`** | **`2`** | Before(`1.650ms`) 대비 **75.0× 단축**(동일 After DB `SELECT count(*)` `1.712ms, hit=50` 대비 **77.82×**); 매칭 `>0` 요청에서는 아예 미실행 |

- **Before vs After End-to-End HTTP 레이턴시 비교 (`GET /api/v1/drugs/identify`, `INFO` 로그, `QA-01` 동일 워밍업·반복, 에러율 `0%`)**:

| 쿼리 / 조건 | Before `p50` / `p95` / `p99` | **After `p50` / `p95` / `p99`** | 개선 효과 |
|---|---:|---:|---|
| `Q1` GIN 캐시 미스 (100회, 워밍업 10) | `12.10` / `14.08` / `15.37 ms` | **`10.30` / `12.23` / `12.85 ms`** | `p50` **`-14.9%`**, `p95` **`-13.1%`**, `p99` **`-16.4%`** (SQL `2→1회`) |
| `Q2` GIN 캐시 미스 (100회, 워밍업 10) | `14.96` / `17.45` / `21.20 ms` | **`13.55` / `16.05` / `17.36 ms`** | `p50` **`-9.4%`**, `p95` **`-8.0%`**, `p99` **`-18.1%`** (SQL `3→2회`) |
| `Q3` GIN 캐시 미스 (100회, 워밍업 10) | `32.18` / `35.08` / `36.31 ms` | **`30.20` / `33.28` / `38.46 ms`** | `p50` **`-6.2%`**, `p95` **`-5.1%`** |
| `Q2` **`C=10` 캐시 미스** (50회, `pool=5`) | `17.26` / `50.32` / `50.62 ms` (`395.72 RPS`) | **`15.92` / `25.47` / `27.95 ms` (`539.93 RPS`)** | `p95` **`-49.4%`**, 처리량 **`+36.4%`** (풀 경합 구간 불필요 쿼리 제거 효과 극대화) |
| `Q1` / `Q2` Redis HIT (200회, 워밍업 20) | `Q1 1.74/2.14ms` · `Q2 1.76/2.14ms` | **`Q1 1.69/2.02ms` (`534.06 RPS`) · `Q2 1.70/2.06ms` (`510.77 RPS`)** | `pg_xact_commit_delta=0`, `pg_tup_returned_delta=0` 회귀 없음 |

---

## 4. QA 계측 중 추가 발견 결함 — Before vs After 검증 완료

### 4.1 `[TASK-P21-DEV-03]` (P1) `HikariCP(pool=5)` 환경 `AFTER_COMMIT` + `REQUIRES_NEW` 커넥션 풀 Self-Deadlock

- **재현 조건**: 운영 기본 설정(`DB_POOL_MAX_SIZE=5`, `DB_POOL_MIN_IDLE=1`)에서 보호자 알림(`CAREGIVER_TAKEN_ALERT`) 수신 대상이 있는 프로필의 복약 체크를 10~20스레드로 동시 요청.
- **Before 근본 원인**: `IntakeLogService`의 외부 `@Transactional` 커밋 시 `AbstractPlatformTransactionManager`가 `cleanupAfterCompletion()`(커넥션 반납) 직전에 `triggerAfterCommit()`을 호출함. 이때 `WebPushEventListener.onWebPushDispatch()`(`@TransactionalEventListener(AFTER_COMMIT)`)가 동기적으로 `NotificationHistoryService.recordNotifications()`(`@Transactional(propagation = REQUIRES_NEW)`)를 호출해 **외부 커넥션을 쥔 채 2번째 DB 커넥션을 요구**하므로, 동시 요청 `>= DB_POOL_MAX_SIZE(5)` 시 100% 커넥션 풀 Self-Deadlock 발생.
- **개선 내용 (`DEV-03`)**: `WebPushNotificationService.sendToUsersAsync()` 내 DB 작업을 모두 Virtual Thread(`notificationExecutor`)로 이전하고, `TransactionInterceptor` 바깥 AOP Advisor(`WebPushDispatchAwaitAdvisor`, `Order: LOWEST_PRECEDENCE - 10`, `@AwaitWebPushDispatch`)가 외부 커넥션 반납 완료 후에만 `awaitDispatchTimeoutMs`를 대기하도록 분리함.

| 검증 지표 (`DB_POOL_MAX_SIZE=5`, 10스레드 상이 10로그 동시 `TAKEN`) | **Before 실측 (`QA-01`)** | **After 실측 (`QA-02`, 5라운드 반복)** | 개선 효과 |
|---|---|---|---|
| 라운드 벽시계 시간 | **`30,076.52 ms`** (30초 정지) | **`69.92 ~ 77.64 ms` (평균 `73.63 ms`)** | **408.5× 단축** (`-99.76%`) |
| HTTP 응답 분포 | `200 OK` 5건 / **`500` 5건 (50% 장애)** | **5/5 라운드 `200 OK` 10/10건, `500` `0건`** | 서버 에러 **100% 해소** |
| 최종 `remainingQuantity` (기대 `90.00`) | `97.00` (오차 `+7.00`) | **5/5 라운드 `90.00` (오차 `0.00`)** | Lost Update **0건** |
| 보호자 알림 (`CAREGIVER_TAKEN_ALERT`) | `2/10건` (**8건 유실**) | **5/5 라운드 `10/10건` (유실 `0건`)** | 알림 유실 **100% 해소** |
| HikariCP 30초 타임아웃 / `WebPushEventListener` 에러 | 타임아웃 **`12건`** / 에러 **`3건`** | 타임아웃 **`0건`** / 에러 **`0건`** / `ERROR` 로그 **`0건`** | Self-Deadlock **완전 해소** |

- **운영 `pool=5` 추가 교차 검증 (각 5라운드, `app_dev03_after_pool5.log`)**:
  - **동일 `intakeLogId` 20스레드 동시 `TAKEN`**: 5/5 라운드 `200 OK` **1건**, `400` **19건**, `5xx` **0건**, `remQty=99.00`(오차 `0.00`), 알림 **1건**, 평균 벽시계 **`69.40 ms`**.
  - **동일 `logIds` 5건 20스레드 동시 `batch-status` (정순/역순 혼합)**: 5/5 라운드 `200 OK` **20건**, `updatedCount > 0` **1건**, `sum(updatedCount)=5`, `5xx` **0건**, `remQty=95.00`(오차 `0.00`), 알림 **1건**, 데드락 **0건**, 평균 벽시계 **`71.08 ms`**.

### 4.2 `[TASK-P21-DEV-04]` (P2) `MfdsPillIdentificationClient` `serviceKey` URL 인코딩 누락으로 인한 실 식약처 `403`

- **재현 조건**: `.env`의 실제 `apis.data.go.kr` Base64 키(`+`, `/`, `=` 포함)로 `MFDS_PILL_ID_ENABLED=true`, `MFDS_PILL_ID_SYNC_ENABLED=true`, `MFDS_PILL_ID_SYNC_ON_STARTUP=true` 기동 (`DB_POOL_MAX_SIZE=5`, `sync-concurrency=8`).
- **Before 근본 원인**: `MfdsPillIdentificationClient.buildPageUri()`가 `MfdsResponseSupport.normalizeServiceKey()`로 `%2B`/`%2F`/`%3D`를 `+`/`/`/`=`로 디코딩한 뒤 리터럴 `.queryParam().encode()`를 호출해 RFC 3986 서브 구분자 `+`/`/`/`=`가 미인코딩 전송되어 `apis.data.go.kr`가 `HTTP 403 Forbidden` 반환.
- **개선 내용 (`DEV-04`)**: `MfdsResponseSupport.normalizeServiceKey()`를 `UriUtils.decode` 기반으로 개선하고 `MfdsPillIdentificationClient`의 `buildIdentifyUri`·`buildPageUri`를 URI 템플릿 변수 확장(`.queryParam("serviceKey", "{serviceKey}").encode().buildAndExpand(...)`)으로 교체함.

| 검증 지표 (실 `apis.data.go.kr` 기동 자동 동기화) | **Before 실측 (`QA-01`)** | **After 실측 (`QA-02`, 코드 우회 없음)** |
|---|---|---|
| 1페이지 응답 및 `HTTP 403` 발생 | 1페이지 **`HTTP 403 Forbidden`** 중단 (`0.78초`) | **`HTTP 200 OK`**, `HTTP 403` **`0건`** |
| 수집 페이지 (`succeededPages / totalPages`) | `0 / 0` (실패 중단) | **`256 / 256` (`failedPages = 0`)** |
| 동기화 건수 및 로컬 DB 적재 | `0건` | `totalCount=25,534`, `upsertedCount=25,523`, 고유 DB 적재 **`25,517건`** (`21 MB`) |
| 전체 동기화 소요 시간 (`PillIdentificationSyncService`) | 중단 (`0.78초`) | **`13,144 ms` (`13.14초`)**, 기동 포함 전체 `23.18초` |

---

## 5. 독립 Gradle 전체 회귀 검증 결과 (`TASK-P21-QA-02`)

- **실행 일시 / 환경**: `2026-12-04`, GraalVM JDK 25 (`C:\Users\parkt\.jdks\graalvm-jdk-25`), `src/` 무변경 상태에서 QA 독립 실행.
- **실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  .\gradlew.bat clean checkstyleMain --rerun checkstyleTest --rerun test --rerun check jacocoTestReport --rerun bootJar --rerun --no-daemon
  ```

| 검증 항목 | 기준선 (Phase 20) | **QA 독립 실측 결과 (Phase 21 Final)** | 판정 |
|---|---:|---:|---|
| JUnit 5 전체 테스트 (`build/test-results/test/TEST-*.xml`) | 101클래스 / 451테스트 | **103개 클래스 / 466개 테스트 100% 통과** (`failures=0, errors=0, skipped=0`, `1m 17s`) | PASS |
| Phase 21 핵심 회귀 테스트 클래스 (11종) | — | `IntakeConcurrencyIntegrationTest`(4/4), `WebPushPoolDeadlockRegressionIntegrationTest`(2/2), `PillIdentificationServiceTest`(9/9), `PillIdentificationSyncServiceTest`(5/5), `MfdsPillIdentificationClientTest`(5/5), `MfdsResponseSupportTest`(5/5), `MfdsPermitClientTest`(4/4), `MfdsEasyDrugClientTest`(6/6), `MfdsDurClientTest`(5/5), `Phase14*`(6/6) 전량 통과 | PASS |
| Checkstyle (`main.xml` / `test.xml`) | `0건` / `0건` | **`main 0건` / `test 0건`** | PASS |
| JaCoCo Line / Instruction / Branch | `91.39%` / `92.59%` / `72.25%` | **`91.55%`** (`+0.16%p`) / **`92.71%`** (`+0.12%p`) / **`72.60%`** (`+0.35%p`) *(Method `94.71%`, Class `99.39%`)* | PASS |
| 실행 JAR (`bootJar`) | `94.73 MB` | **`94.74 MB`** (`99,338,207 bytes`, Phase B 실구동 검증 완료) | PASS |

---

## 6. 재현 방법 및 무결성·정리 검증

### 6.1 로컬 인프라 및 Gradle 회귀 재현

```powershell
# 1. 로컬 PostgreSQL 18 + Redis 7 컨테이너 확인
docker compose up -d postgres redis

# 2. 독립 Gradle 전체 회귀 + bootJar 빌드 (JDK 25)
$env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
.\gradlew.bat clean checkstyleMain --rerun checkstyleTest --rerun test --rerun check jacocoTestReport --rerun bootJar --rerun --no-daemon

# 3. 격리 임시 DB 생성 (기존 yakieum DB 무영향)
docker exec yakieum-postgres psql -U phillog_user -d postgres -c "CREATE DATABASE yakieum_bench_p21_after;"

# 4. 측정 완료 후 임시 DB 삭제 및 잔여 확인
docker exec yakieum-postgres psql -U phillog_user -d postgres -c "DROP DATABASE IF EXISTS yakieum_bench_p21_after;"
```

### 6.2 무결성 및 잔여 데이터 `0건` 확인 (`TASK-P21-QA-02`)

- **Before 원시 증거 불변 검증**: `TASK-P21-QA-01` 원시 결과 15개 파일(`scratch/p21_benchmark/results/`)의 실행 전후 SHA-256 해시 **15/15 100% 일치**(`0 bytes changed`).
- **제품 소스 무변경 검증**: QA 작업 전후 `git diff -- src` SHA-256 해시 일치(`QA`의 `src/main/`·`src/test/` 수정 `0건`).
- **임시 리소스 정리 완료**: `yakieum_bench_p21_after` 삭제(`REMAINING_BENCH_DBS=0`), 기존 `yakieum` DB 무변동(`users=0`, `pill_identification_items=0`), Redis `DBSIZE=0`, 임시 앱 포트(`18091`, `19081`) Listen 프로세스 `0건`.
