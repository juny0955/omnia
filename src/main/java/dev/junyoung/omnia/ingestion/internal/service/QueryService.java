package dev.junyoung.omnia.ingestion.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.ingestion.internal.repository.InboxQueryRepository;
import dev.junyoung.omnia.ingestion.processing.InboxNotFoundException;
import dev.junyoung.omnia.ingestion.query.InboxDetail;
import dev.junyoung.omnia.ingestion.query.InboxListQuery;
import dev.junyoung.omnia.ingestion.query.InboxQuery;
import dev.junyoung.omnia.ingestion.query.InboxStats;
import dev.junyoung.omnia.ingestion.query.InboxSummary;
import dev.junyoung.omnia.ingestion.query.TargetHistory;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QueryService implements InboxQuery {

	private final InboxQueryRepository repository;

	@Override
	public List<TargetHistory> historyOf(String targetDomain, String targetType, UUID targetId) {
		return repository.historyOf(targetDomain, targetType, targetId);
	}

	@Override
	public List<InboxSummary> list(InboxListQuery query) {
		return repository.list(query);
	}

	@Override
	public InboxStats stats() {
		return repository.stats();
	}

	@Override
	public InboxDetail get(UUID id) {
		return repository.find(id).orElseThrow(() -> new InboxNotFoundException(id));
	}
}
