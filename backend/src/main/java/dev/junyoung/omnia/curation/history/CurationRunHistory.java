package dev.junyoung.omnia.curation.history;

import java.util.List;
import java.util.UUID;

/** 큐레이션 실행 이력을 조회한다. */
public interface CurationRunHistory {

	List<CurationRunSummary> list(CurationRunQuery query);

	/**
	 * @throws CurationRunNotFoundException 실행 이력이 없을 때
	 */
	CurationRunDetail get(UUID runId);
}
