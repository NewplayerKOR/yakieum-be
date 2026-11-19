-- =============================================================================
-- V2__add_drug_caches_pg_trgm_index.sql
-- PostgreSQL pg_trgm 확장 및 drug_caches.item_name 부분 문자열 폴백 검색 GIN 인덱스
-- (기존 DB baseline-on-migrate 환경과 신규 DB 모두 멱등하게 적용됨)
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS idx_drug_caches_item_name_trgm
    ON drug_caches USING gin (item_name gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_drug_caches_item_name_lower_trgm
    ON drug_caches USING gin (LOWER(item_name) gin_trgm_ops);
