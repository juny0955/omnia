-- 문서가 수정되기 직전의 버전을 보관한다.
CREATE TABLE project.document_history
(
    document_id UUID         NOT NULL REFERENCES project.document (id),
    version     INTEGER      NOT NULL,
    title       VARCHAR(200) NOT NULL,
    body        TEXT         NOT NULL,
    type        VARCHAR(20)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    PRIMARY KEY (document_id, version),
    CHECK (version >= 1),
    CHECK (btrim(title) <> ''),
    CHECK (type IN ('CONTEXT', 'DESIGN', 'DECISION', 'NOTE'))
);
