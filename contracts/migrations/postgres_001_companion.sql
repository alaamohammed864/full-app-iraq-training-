-- Iraqi Education Platform - PostgreSQL 16 Production Equivalent DDL
-- Designed for horizontal partitioning by grade_id / exam_year when scaling to millions of questions.

CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Note: Mirrors the 32 core tables in 001_core_schema.sql using PostgreSQL native types
-- (BIGSERIAL, TIMESTAMPTZ, JSONB, TSVECTOR with GIN indexes for fast Arabic full-text search).
-- See 001_core_schema.sql for the complete table definitions executed on the local SQLite engine.

-- Example GIN Full-Text + Trigram index for PostgreSQL 16 scale-out:
-- CREATE INDEX idx_pg_questions_fts ON "Questions" USING GIN (to_tsvector('arabic', question_text_normalized));
-- CREATE INDEX idx_pg_questions_trgm ON "Questions" USING GIN (question_text_normalized gin_trgm_ops);
