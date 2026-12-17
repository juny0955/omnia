package dev.junyoung.omnia.curation.internal.processing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.ProjectProposal;
import dev.junyoung.omnia.curation.internal.executor.ProjectDecision;
import dev.junyoung.omnia.project.document.CreateProjectDocumentCommand;
import dev.junyoung.omnia.project.document.UpdateProjectDocumentCommand;

/** 읽은 버전으로 프로젝트 변경을 검증한다. */
public class ProjectDecisionValidator {

	private final int maxChanges;
	private final int maxBodyChars;

	public ProjectDecisionValidator(int maxChanges, int maxBodyChars) {
		this.maxChanges = maxChanges;
		this.maxBodyChars = maxBodyChars;
	}

	public sealed interface Change permits Create, Update {
	}

	public record Create(CreateProjectDocumentCommand command) implements Change {
	}

	public record Update(UpdateProjectDocumentCommand command) implements Change {
	}

	public record Result(ProjectDecision.Action action, String reason, List<Change> changes) {
		public Result {
			changes = List.copyOf(changes);
		}
	}

	public Result validate(ProjectProposal proposal, UUID projectId, UUID agentId) {
		return validate(proposal, projectId, agentId, maxChanges);
	}

	public Result validate(ProjectProposal proposal, UUID projectId, UUID agentId, int maxChanges) {
		if (proposal == null || proposal.decision() == null || proposal.decision().action() == null) {
			throw new InvalidDecisionException("결정에 action이 필요하다");
		}
		ProjectDecision decision = proposal.decision();
		List<ProjectDecision.Change> changes = decision.changes() == null ? List.of() : decision.changes();
		if (decision.action() == ProjectDecision.Action.REJECT) {
			if (decision.reason() == null || decision.reason().isBlank() || !changes.isEmpty()) {
				throw new InvalidDecisionException("REJECT에는 사유가 필요하고 변경은 없어야 한다");
			}
			return new Result(decision.action(), decision.reason().strip(), List.of());
		}
		if (changes.size() > maxChanges) {
			throw new InvalidDecisionException("변경은 최대 " + maxChanges + "개까지 허용된다");
		}
		List<Change> valid = new ArrayList<>();
		Set<UUID> updated = new HashSet<>();
		for (ProjectDecision.Change change : changes) {
			if (change == null || change.type() == null) {
				throw new InvalidDecisionException("변경 유형이 필요하다");
			}
			if (change.body() != null && (change.body().isBlank() || change.body().length() > maxBodyChars)) {
				throw new InvalidDecisionException("본문은 비어 있을 수 없고 " + maxBodyChars + "자 이하여야 한다");
			}
			try {
				switch (change.type()) {
					case CREATE -> {
						if (change.id() != null || change.body() == null) {
							throw new InvalidDecisionException("CREATE에는 id 없이 본문이 필요하다");
						}
						valid.add(new Create(new CreateProjectDocumentCommand(projectId, change.title(), change.body(),
							change.documentType(), agentId)));
					}
					case UPDATE -> {
						UUID id = change.id();
						if (id == null || !proposal.readVersions().containsKey(id)) {
							throw new InvalidDecisionException("읽지 않은 문서는 수정할 수 없다: " + id);
						}
						if (!updated.add(id)) {
							throw new InvalidDecisionException("같은 문서를 두 번 수정할 수 없다: " + id);
						}
						if (change.body() != null && proposal.truncatedDocumentIds().contains(id)) {
							throw new InvalidDecisionException("본문이 잘려 읽힌 문서는 본문을 바꿀 수 없다: " + id);
						}
						valid.add(new Update(new UpdateProjectDocumentCommand(id, proposal.readVersions().get(id),
							change.title(), change.body(), change.documentType(), agentId)));
					}
				}
			} catch (IllegalArgumentException e) {
				throw new InvalidDecisionException("잘못된 변경: " + e.getMessage(), e);
			}
		}
		return new Result(decision.action(), null, valid);
	}
}
