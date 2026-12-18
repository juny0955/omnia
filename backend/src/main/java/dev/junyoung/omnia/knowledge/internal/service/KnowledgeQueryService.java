package dev.junyoung.omnia.knowledge.internal.service;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.knowledge.read.DocumentDetail;
import dev.junyoung.omnia.knowledge.read.DocumentListItem;
import dev.junyoung.omnia.knowledge.read.DocumentListQuery;
import dev.junyoung.omnia.knowledge.read.DocumentSummary;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.knowledge.read.KnowledgeGraph;
import dev.junyoung.omnia.knowledge.read.KnowledgeSearchQuery;
import dev.junyoung.omnia.knowledge.read.KnowledgeStats;
import dev.junyoung.omnia.knowledge.read.TagCount;
import dev.junyoung.omnia.knowledge.internal.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class KnowledgeQueryService implements KnowledgeReader {

	private static final Duration RECENT = Duration.ofDays(7);

	private final DocumentRepository documentRepository;
	private final Clock clock;

	@Override
	public List<DocumentSummary> search(KnowledgeSearchQuery query) {
		return documentRepository.search(query);
	}

	@Override
	public List<DocumentListItem> list(DocumentListQuery query) {
		return documentRepository.list(query);
	}

	@Override
	public Optional<DocumentDetail> get(UUID id) {
		return documentRepository.find(id);
	}

	@Override
	public KnowledgeStats stats() {
		return documentRepository.stats(OffsetDateTime.now(clock).minus(RECENT));
	}

	@Override
	public List<TagCount> listTags() {
		return documentRepository.listTags();
	}

	@Override
	public KnowledgeGraph graph() {
		return documentRepository.graph();
	}
}
