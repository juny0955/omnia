CREATE SCHEMA IF NOT EXISTS knowledge;

-- 검증된 지식 문서 (현재 상태만 보관)
CREATE TABLE knowledge.document
(
    id         UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    title      TEXT        NOT NULL,
    body       TEXT        NOT NULL,
    metadata   JSONB       NOT NULL DEFAULT '{}',
    version    INTEGER     NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK (btrim(title) <> ''),
    CHECK (version >= 1),
    CHECK (updated_at >= created_at)
);

-- 문서 태그
CREATE TABLE knowledge.tag
(
    id   INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name TEXT NOT NULL UNIQUE,

    CHECK (btrim(name) <> ''),
    CHECK (name = lower(btrim(name)))
);

--
CREATE TABLE knowledge.document_tag
(
    document_id UUID NOT NULL
        REFERENCES knowledge.document (id) ON DELETE CASCADE,
    tag_id      INTEGER NOT NULL
        REFERENCES knowledge.tag (id) ON DELETE CASCADE,

    PRIMARY KEY (document_id, tag_id)
);

-- 문서 간 관계 (한쪽 방향만 저장하고 역방향은 조회로 찾는다)
CREATE TABLE knowledge.document_link
(
    from_id    UUID        NOT NULL
        REFERENCES knowledge.document (id) ON DELETE CASCADE,
    to_id      UUID        NOT NULL
        REFERENCES knowledge.document (id) ON DELETE CASCADE,
    relation   VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (from_id, to_id, relation),
    CHECK (from_id <> to_id),
    CHECK (relation IN ('RELATED', 'PREREQUISITE', 'PART_OF', 'SUPERSEDES')),
    CHECK (relation <> 'RELATED' OR from_id < to_id)
);

-- 태그로 문서 조회
CREATE INDEX idx_document_tag_tag_id ON knowledge.document_tag (tag_id);

-- 역링크 조회
CREATE INDEX idx_document_link_to ON knowledge.document_link (to_id);
