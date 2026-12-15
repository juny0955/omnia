-- ILIKE '%단어%' 부분 일치 검색이 인덱스를 타도록 trigram GIN 인덱스를 둔다
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX idx_document_title_trgm ON knowledge.document USING gin (title gin_trgm_ops);
CREATE INDEX idx_document_summary_trgm ON knowledge.document USING gin (summary gin_trgm_ops);
CREATE INDEX idx_document_body_trgm ON knowledge.document USING gin (body gin_trgm_ops);
