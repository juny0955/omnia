-- 목록·검색 결과에서 본문을 열기 전에 읽을지 판단하는 한 줄 요약
ALTER TABLE knowledge.document
    ADD COLUMN summary TEXT NOT NULL,
    ADD CONSTRAINT document_summary_not_blank CHECK (btrim(summary) <> ''),
    ADD CONSTRAINT document_summary_length CHECK (char_length(summary) <= 500);
