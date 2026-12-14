package dev.junyoung.omnia.ingestion.internal.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.ingestion.internal.repository.InboxQueryRepository;
import dev.junyoung.omnia.ingestion.query.InboxListQuery;
import dev.junyoung.omnia.ingestion.query.InboxQuery;
import dev.junyoung.omnia.ingestion.query.InboxStats;
import dev.junyoung.omnia.ingestion.query.InboxSummary;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QueryService implements InboxQuery {

	private final InboxQueryRepository repository;

	@Override
	public List<InboxSummary> list(InboxListQuery query) {
		return repository.list(query);
	}

	@Override
	public InboxStats stats() {
		return repository.stats();
	}
}
