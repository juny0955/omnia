CREATE SCHEMA IF NOT EXISTS project;

-- 프로젝트의 기본 정보와 목표
CREATE TABLE project.project
(
    id             UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    name           VARCHAR(100) NOT NULL,
    description    TEXT         NOT NULL DEFAULT '',
    goal           TEXT         NOT NULL DEFAULT '',
    repository_url TEXT,
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CHECK (btrim(name) <> ''),
    CHECK (status IN ('ACTIVE', 'COMPLETED', 'ARCHIVED'))
);

-- 프로젝트에 종속된 문서. Knowledge와는 분리한다.
-- version은 동시성 제어용이며 이력은 저장하지 않는다.
CREATE TABLE project.document
(
    id         UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    project_id UUID         NOT NULL REFERENCES project.project (id),
    title      VARCHAR(200) NOT NULL,
    body       TEXT         NOT NULL DEFAULT '',
    type       VARCHAR(20)  NOT NULL,
    version    INTEGER      NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CHECK (btrim(title) <> ''),
    CHECK (type IN ('CONTEXT', 'DESIGN', 'DECISION', 'NOTE')),
    CHECK (version >= 1)
);
CREATE INDEX idx_document_project ON project.document (project_id, type);

-- 작업. parent_id로 하위 작업을 만든다. 같은 프로젝트 소속과 순환 방지는 애플리케이션에서 검증한다.
-- created_by_agent_id는 다른 모듈의 값이라 FK를 걸지 않으며, NULL이면 사용자가 만든 작업이다.
-- version은 동시성 제어용이다.
CREATE TABLE project.task
(
    id                  UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    project_id          UUID         NOT NULL REFERENCES project.project (id),
    parent_id           UUID REFERENCES project.task (id),
    title               VARCHAR(200) NOT NULL,
    description         TEXT         NOT NULL DEFAULT '',
    status              VARCHAR(20)  NOT NULL DEFAULT 'TODO',
    priority            VARCHAR(20)  NOT NULL DEFAULT 'MEDIUM',
    created_by_agent_id UUID,
    version             INTEGER      NOT NULL DEFAULT 1,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CHECK (btrim(title) <> ''),
    CHECK (status IN ('TODO', 'IN_PROGRESS', 'BLOCKED', 'DONE', 'CANCELLED')),
    CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CHECK (parent_id IS NULL OR parent_id <> id),
    CHECK (version >= 1)
);
CREATE INDEX idx_task_project_status ON project.task (project_id, status);
CREATE INDEX idx_task_parent ON project.task (parent_id) WHERE parent_id IS NOT NULL;

-- 작업 도중 남기는 진행 상황과 인수인계. 대화 전문은 저장하지 않는다.
-- agent_id는 다른 모듈의 값이라 FK를 걸지 않으며, NULL이면 사용자가 쓴 기록이다.
CREATE TABLE project.task_note
(
    id         UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    task_id    UUID        NOT NULL REFERENCES project.task (id),
    agent_id   UUID,
    type       VARCHAR(20) NOT NULL,
    body       TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK (type IN ('COMMENT', 'PROGRESS', 'BLOCKER', 'HANDOFF', 'RESULT')),
    CHECK (btrim(body) <> '')
);
CREATE INDEX idx_task_note_task_created ON project.task_note (task_id, created_at DESC);

-- 프로젝트 안의 변경 기록. 애플리케이션이 변경과 같은 트랜잭션에서 남긴다.
-- subject_id는 작업이나 문서 등 대상의 id이며 삭제돼도 기록은 남아야 하므로 FK를 걸지 않는다.
CREATE TABLE project.activity
(
    id           UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    project_id   UUID        NOT NULL REFERENCES project.project (id),
    subject_type VARCHAR(20) NOT NULL,
    subject_id   UUID        NOT NULL,
    action       VARCHAR(30) NOT NULL,
    agent_id     UUID,
    payload      JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK (btrim(subject_type) <> ''),
    CHECK (btrim(action) <> '')
);
CREATE INDEX idx_activity_project_created ON project.activity (project_id, created_at DESC);
CREATE INDEX idx_activity_subject ON project.activity (subject_type, subject_id, created_at DESC);
