package dev.junyoung.omnia.curation.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.curation.history.CurationRunDetail;
import dev.junyoung.omnia.curation.history.CurationRunHistory;
import dev.junyoung.omnia.curation.history.CurationRunNotFoundException;
import dev.junyoung.omnia.curation.history.CurationRunQuery;
import dev.junyoung.omnia.curation.history.CurationRunSummary;
import dev.junyoung.omnia.curation.internal.repository.CurationRunQueryRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class CurationRunHistoryService implements CurationRunHistory {

	private final CurationRunQueryRepository runs;

	@Override
	@Transactional(readOnly = true)
	public List<CurationRunSummary> list(CurationRunQuery query) {
		return runs.list(query);
	}

	@Override
	@Transactional(readOnly = true)
	public CurationRunDetail get(UUID runId) {
		CurationRunSummary run = runs.find(runId).orElseThrow(() -> new CurationRunNotFoundException(runId));
		return new CurationRunDetail(run, runs.instructions(runId), runs.items(runId));
	}
}
