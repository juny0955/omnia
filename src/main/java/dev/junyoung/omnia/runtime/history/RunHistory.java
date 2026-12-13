package dev.junyoung.omnia.runtime.history;

import java.util.List;
import java.util.UUID;

/** 에이전트 실행 이력을 조회한다. */
public interface RunHistory {

	List<RunSummary> list(RunQuery query);

	/**
	 * @throws RunNotFoundException 실행 이력이 없을 때
	 */
	RunDetail get(UUID runId);
}
