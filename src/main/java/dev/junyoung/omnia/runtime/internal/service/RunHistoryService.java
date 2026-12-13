package dev.junyoung.omnia.runtime.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.runtime.history.RunDetail;
import dev.junyoung.omnia.runtime.history.RunHistory;
import dev.junyoung.omnia.runtime.history.RunNotFoundException;
import dev.junyoung.omnia.runtime.history.RunQuery;
import dev.junyoung.omnia.runtime.history.RunSummary;
import dev.junyoung.omnia.runtime.internal.repository.RunQueryRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class RunHistoryService implements RunHistory {

	private final RunQueryRepository runs;

	@Override
	@Transactional(readOnly = true)
	public List<RunSummary> list(RunQuery query) {
		return runs.list(query);
	}

	@Override
	@Transactional(readOnly = true)
	public RunDetail get(UUID runId) {
		RunSummary run = runs.find(runId).orElseThrow(() -> new RunNotFoundException(runId));
		return new RunDetail(run, runs.items(runId));
	}
}
