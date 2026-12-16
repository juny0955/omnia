package dev.junyoung.omnia.curation.internal.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.curation.AppliedChange;
import dev.junyoung.omnia.curation.AppliedDocument;
import dev.junyoung.omnia.curation.AppliedLink;
import dev.junyoung.omnia.curation.AppliedProjectDocument;
import dev.junyoung.omnia.curation.CreateChange;
import dev.junyoung.omnia.curation.CurationChange;
import dev.junyoung.omnia.curation.CurationResult;
import dev.junyoung.omnia.curation.DocumentTarget;
import dev.junyoung.omnia.curation.InboxCuration;
import dev.junyoung.omnia.curation.LinkChange;
import dev.junyoung.omnia.curation.ProjectCreateChange;
import dev.junyoung.omnia.curation.ProjectUpdateChange;
import dev.junyoung.omnia.curation.UpdateChange;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.ingestion.processing.InboxProcessing;
import dev.junyoung.omnia.ingestion.processing.ProcessingOperation;
import dev.junyoung.omnia.ingestion.processing.ProcessingResult;
import dev.junyoung.omnia.knowledge.write.CreateDocumentCommand;
import dev.junyoung.omnia.knowledge.write.DocumentWriteResult;
import dev.junyoung.omnia.knowledge.write.KnowledgeWriter;
import dev.junyoung.omnia.knowledge.write.LinkCommand;
import dev.junyoung.omnia.knowledge.write.LinkWriteResult;
import dev.junyoung.omnia.knowledge.write.UpdateDocumentCommand;
import dev.junyoung.omnia.knowledge.write.WriteOperation;
import dev.junyoung.omnia.project.document.CreateProjectDocumentCommand;
import dev.junyoung.omnia.project.document.ProjectDocumentWriteResult;
import dev.junyoung.omnia.project.document.ProjectDocumentWriter;
import dev.junyoung.omnia.project.document.UpdateProjectDocumentCommand;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CurationService implements InboxCuration {

	private static final String KNOWLEDGE = "knowledge";
	private static final String DOCUMENT = "document";
	private static final String DOCUMENT_LINK = "document_link";

	private final InboxProcessing processing;
	private final KnowledgeWriter writer;
	private final ProjectDocumentWriter projectWriter;

	@Override
	public Optional<ClaimedInbox> claim() {
		return processing.claim();
	}

	@Override
	public void release(UUID inboxId) {
		processing.release(inboxId);
	}

	@Override
	@Transactional
	public CurationResult complete(UUID inboxId, UUID agentId, List<CurationChange> changes) {
		Application application = new Application();
		for (CurationChange change : (changes == null) ? List.<CurationChange>of() : changes) {
			application.apply(change, agentId);
		}
		processing.complete(inboxId, agentId, application.results);
		return new CurationResult(application.applied);
	}

	@Override
	public void reject(UUID inboxId, UUID agentId, String reason) {
		processing.reject(inboxId, agentId, reason);
	}

	@Override
	public InboxStatus fail(UUID inboxId, UUID agentId, String errorMessage) {
		return processing.fail(inboxId, agentId, errorMessage);
	}

	/** complete 한 번의 적용 상태. 같은 요청에서 만든 문서의 ref → id가 여기에만 머문다. */
	private final class Application {

		private final Map<String, UUID> refs = new HashMap<>();
		private final List<AppliedChange> applied = new ArrayList<>();
		private final List<ProcessingResult> results = new ArrayList<>();

		void apply(CurationChange change, UUID agentId) {
			switch (change) {
				case CreateChange c -> create(c);
				case UpdateChange u -> update(u);
				case LinkChange l -> link(l);
				case ProjectCreateChange c -> createProject(c.command(), agentId);
				case ProjectUpdateChange u -> updateProject(u.command(), agentId);
			}
		}

		private void createProject(CreateProjectDocumentCommand command, UUID agentId) {
			ProjectDocumentWriteResult result = projectWriter.create(new CreateProjectDocumentCommand(
				command.projectId(), command.title(), command.body(), command.type(), agentId));
			recordProject(result.id(), WriteOperation.CREATE);
		}

		private void updateProject(UpdateProjectDocumentCommand command, UUID agentId) {
			ProjectDocumentWriteResult result = projectWriter.update(new UpdateProjectDocumentCommand(
				command.id(), command.expectedVersion(), command.title(), command.body(), command.type(), agentId));
			recordProject(result.id(), result.changed() ? WriteOperation.UPDATE : WriteOperation.UNCHANGED);
		}

		private void recordProject(UUID id, WriteOperation operation) {
			applied.add(new AppliedProjectDocument(id, operation));
			results.add(new ProcessingResult("project", DOCUMENT, id, toProcessing(operation)));
		}

		private void create(CreateChange change) {
			if (change.ref() != null && refs.containsKey(change.ref())) {
				throw new IllegalArgumentException("duplicate ref: " + change.ref());
			}
			DocumentWriteResult result = writer.create(new CreateDocumentCommand(
				change.title(), change.summary(), change.body(),
				change.tagIds(), change.newTagNames(), change.metadata()));
			if (change.ref() != null) {
				refs.put(change.ref(), result.id());
			}
			record(change.ref(), result);
		}

		private void update(UpdateChange change) {
			DocumentWriteResult result = writer.update(new UpdateDocumentCommand(
				change.id(), change.title(), change.summary(), change.body(),
				change.tagIds(), change.newTagNames(), change.metadata()));
			record(null, result);
		}

		private void link(LinkChange change) {
			LinkWriteResult result = writer.link(
				new LinkCommand(resolve(change.from()), resolve(change.to()), change.relation()));
			applied.add(new AppliedLink(result.fromId(), result.toId(), result.relation(), result.operation()));
			results.add(linkResult(result));
		}

		private void record(String ref, DocumentWriteResult result) {
			applied.add(new AppliedDocument(ref, result.id(), result.operation()));
			results.add(documentResult(result));
		}

		private UUID resolve(DocumentTarget target) {
			if (target.id() != null) {
				return target.id();
			}
			UUID id = refs.get(target.ref());
			if (id == null) {
				throw new IllegalArgumentException("unknown ref: " + target.ref()
					+ " (a ref must be created earlier in the same request)");
			}
			return id;
		}
	}

	private static ProcessingResult documentResult(DocumentWriteResult result) {
		return new ProcessingResult(KNOWLEDGE, DOCUMENT, result.id(), toProcessing(result.operation()));
	}

	private static ProcessingResult linkResult(LinkWriteResult result) {
		return new ProcessingResult(KNOWLEDGE, DOCUMENT_LINK, result.fromId(), toProcessing(result.operation()));
	}

	private static ProcessingOperation toProcessing(WriteOperation operation) {
		return switch (operation) {
			case CREATE -> ProcessingOperation.CREATE;
			case UPDATE -> ProcessingOperation.UPDATE;
			case DELETE -> ProcessingOperation.DELETE;
			case UNCHANGED -> ProcessingOperation.UNCHANGED;
		};
	}
}
