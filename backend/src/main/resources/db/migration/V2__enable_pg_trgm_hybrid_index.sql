-- ============================================================================
-- DeepSight V2 启用 pg_trgm 三元组索引，支撑中英文技术专有名词关键词召回与 RRF 混合检索
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS idx_kb_vector_content_trgm
    ON kb_vector USING gin (content gin_trgm_ops);
