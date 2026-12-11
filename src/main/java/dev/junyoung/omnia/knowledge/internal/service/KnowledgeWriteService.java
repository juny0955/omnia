package dev.junyoung.omnia.knowledge.internal.service;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.knowledge.DocumentNotFoundException;
import dev.junyoung.omnia.knowledge.internal.repository.DocumentWriteRepository;
import dev.junyoung.omnia.knowledge.internal.repository.DocumentWriteRepository.Snapshot;
import dev.junyoung.omnia.knowledge.write.CreateDocumentCommand;
import dev.junyoung.omnia.knowledge.write.DocumentWriteResult;
import dev.junyoung.omnia.knowledge.write.KnowledgeWriter;
import dev.junyoung.omnia.knowledge.write.LinkCommand;
import dev.junyoung.omnia.knowledge.write.LinkWriteResult;
import dev.junyoung.omnia.knowledge.write.UpdateDocumentCommand;
import dev.junyoung.omnia.knowledge.write.WriteOperation;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class KnowledgeWriteService implements KnowledgeWriter {

	private final DocumentWriteRepository repository;

	@Override
	public DocumentWriteResult create(CreateDocumentCommand command) {
		List<Integer> tagIds = resolveTags(command.tagIds(), command.newTagNames());
		return new DocumentWriteResult(repository.insert(command, tagIds), WriteOperation.CREATE);
	}

	@Override
	public DocumentWriteResult update(UpdateDocumentCommand command) {
		UUID id = command.id();
		Snapshot current = repository.findSnapshot(id).orElseThrow(() -> new DocumentNotFoundException(id));

		String title = changed(command.title(), current.title());
		String summary = changed(command.summary(), current.summary());
		String body = changed(command.body(), current.body());
		var metadata = command.metadata() != null
			&& !DocumentWriteRepository.toTree(command.metadata()).equals(current.metadata())
			? command.metadata() : null;
		List<Integer> tagIds = (command.tagIds() == null && command.newTagNames() == null)
			? null : resolveTags(command.tagIds(), command.newTagNames());
		boolean tagsChanged = tagIds != null && !new HashSet<>(tagIds).equals(current.tagIds());

		if (title == null && summary == null && body == null && metadata == null && !tagsChanged) {
			return new DocumentWriteResult(id, WriteOperation.UNCHANGED);
		}
		repository.update(id, title, summary, body, metadata);
		if (tagsChanged) {
			repository.replaceTags(id, tagIds);
		}
		return new DocumentWriteResult(id, WriteOperation.UPDATE);
	}

	@Override
	public LinkWriteResult link(LinkCommand command) {
		requireExists(command);
		boolean inserted = repository.insertLink(command.fromId(), command.toId(), command.relation());
		return result(command, inserted ? WriteOperation.CREATE : WriteOperation.UNCHANGED);
	}

	@Override
	public LinkWriteResult unlink(LinkCommand command) {
		boolean deleted = repository.deleteLink(command.fromId(), command.toId(), command.relation());
		return result(command, deleted ? WriteOperation.DELETE : WriteOperation.UNCHANGED);
	}

	private List<Integer> resolveTags(List<Integer> tagIds, List<String> newTagNames) {
		Set<Integer> resolved = new LinkedHashSet<>(tagIds == null ? List.of() : tagIds);
		resolved.addAll(repository.ensureTags(newTagNames == null ? List.of() : newTagNames));
		return List.copyOf(resolved);
	}

	private void requireExists(LinkCommand command) {
		for (UUID id : new UUID[] {command.fromId(), command.toId()}) {
			if (!repository.exists(id)) {
				throw new DocumentNotFoundException(id);
			}
		}
	}

	private static String changed(String requested, String current) {
		return requested != null && !requested.equals(current) ? requested : null;
	}

	private static LinkWriteResult result(LinkCommand command, WriteOperation operation) {
		return new LinkWriteResult(command.fromId(), command.toId(), command.relation(), operation);
	}
}
