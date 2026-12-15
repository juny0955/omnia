package dev.junyoung.omnia.project.document;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectDocumentReader {

	Optional<ProjectDocumentView> get(UUID id);

	/** 본문 없이 최근 수정한 순서로 돌려준다. type이 null이면 모든 유형을 돌려준다. */
	List<ProjectDocumentSummary> list(UUID projectId, DocumentType type);
}
