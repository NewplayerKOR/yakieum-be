-- =============================================================================
-- PostgreSQL 전용: drug_caches.item_name 부분 문자열(LIKE/ILIKE '%keyword%') 폴백 검색 가속 인덱스
--
-- 배경:
--   DrugCacheRepository.findByItemNameContainingIgnoreCaseOrderByItemNameAsc는
--   선행 와일드카드('%keyword%')를 포함하므로 일반 B-Tree 인덱스(idx_drug_caches_item_name)를
--   활용하지 못하고 Full Table Scan이 발생한다.
--   PostgreSQL pg_trgm 확장과 GIN 인덱스를 적용하면 부분 문자열 폴백 검색을 인덱스로 가속할 수 있다.
--
-- 적용 가이드:
--   1) 사전 권한: CREATE EXTENSION은 DB 슈퍼유저 또는 rds_superuser 등 확장 설치 권한이 필요하다.
--      운영/로컬 PostgreSQL에 1회 수동 적용하거나 TASK-P09-QA-02(Flyway) 마이그레이션으로 편입한다.
--   2) Hibernate 6/7 PostgreSQLDialect의 ContainingIgnoreCase 쿼리 형태(ILIKE 또는 LOWER(item_name) LIKE)
--      양쪽 모두를 안정적으로 가속하기 위해 원문 및 LOWER 표현식 GIN 인덱스를 멱등하게 제공한다.
--   3) 적용 후 검증 예시:
--      EXPLAIN ANALYZE
--      SELECT * FROM drug_caches
--      WHERE LOWER(item_name) LIKE LOWER('%타이레놀%')
--      ORDER BY item_name ASC
--      LIMIT 20;
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS idx_drug_caches_item_name_trgm
    ON drug_caches USING gin (item_name gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_drug_caches_item_name_lower_trgm
    ON drug_caches USING gin (LOWER(item_name) gin_trgm_ops);
