CREATE TABLE curation.run_learning
(
    run_id UUID PRIMARY KEY REFERENCES curation.run (id) ON DELETE CASCADE,
    examined INTEGER NOT NULL,
    duplicates INTEGER NOT NULL,
    proposed INTEGER NOT NULL,
    attached INTEGER NOT NULL,
    findings INTEGER NOT NULL,
    suppressed INTEGER NOT NULL,
    deferred INTEGER NOT NULL
);
