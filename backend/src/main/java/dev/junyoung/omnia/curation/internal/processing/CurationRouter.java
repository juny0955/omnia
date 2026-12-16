package dev.junyoung.omnia.curation.internal.processing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.internal.DecisionProperties;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.BooleanQuestion;
import dev.junyoung.omnia.decision.ChoiceDecision;
import dev.junyoung.omnia.decision.ChoiceQuestion;
import dev.junyoung.omnia.decision.Decisions;
import dev.junyoung.omnia.decision.Policy;
import dev.junyoung.omnia.decision.Subject;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.project.core.ProjectReader;
import dev.junyoung.omnia.project.core.ProjectStatus;
import dev.junyoung.omnia.project.core.ProjectView;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CurationRouter {

	private static final Policy<BooleanDecision> VALUE = new Policy<>("inbox.routing-value",
		new BooleanQuestion("범용 지식이나 특정 프로젝트에서 나중에 다시 쓸 가치가 있는가?"));
	private static final Policy<BooleanDecision> KNOWLEDGE = new Policy<>("inbox.domain-knowledge",
		new BooleanQuestion("특정 프로젝트 밖에서도 다시 쓸 수 있는 범용 지식이 들어 있는가?"));
	private static final Policy<BooleanDecision> PROJECT = new Policy<>("inbox.domain-project",
		new BooleanQuestion("특정 프로젝트에만 해당하는 설계, 결정, 규칙, 맥락이 들어 있는가?"));
	private static final String NONE = "해당 없음";
	private final Decisions decisions;
	private final DecisionProperties properties;
	private final ProjectReader projects;

	public record Target(UUID projectId) {
		public static Target knowledge() { return new Target(null); }
		public static Target project(UUID id) { return new Target(id); }
	}

	public record Result(List<Target> targets, String rejectionReason) {
		public Result { targets = List.copyOf(targets); }
	}

	public Result route(ClaimedInbox item, UUID agentId) {
		if (!properties.enabled()) return new Result(List.of(Target.knowledge()), null);
		String content = item.content().length() <= 10_000 ? item.content() : item.content().substring(0, 10_000);
		String state = item.title() == null ? content : item.title() + "\n\n" + content;
		Subject subject = new Subject("inbox", item.id());
		if (decisions.decide(VALUE, state, agentId, subject).probability() <= properties.rejectBelow())
			return new Result(List.of(), "보존 가치 낮음");
		boolean knowledge = decisions.decide(KNOWLEDGE, state, agentId, subject).probability() > properties.domainThreshold();
		boolean project = decisions.decide(PROJECT, state, agentId, subject).probability() > properties.domainThreshold();
		List<Target> targets = new ArrayList<>();
		if (knowledge) targets.add(Target.knowledge());
		if (project) {
			UUID id = selectProject(item, state, agentId, subject);
			if (id != null) targets.add(Target.project(id));
		}
		return new Result(targets, targets.isEmpty() ? (project ? "해당 프로젝트 없음" : "어느 도메인도 아님") : null);
	}

	private UUID selectProject(ClaimedInbox item, String state, UUID agentId, Subject subject) {
		Object hint = item.metadata().get("projectId");
		if (hint instanceof String value) {
			try {
				UUID id = UUID.fromString(value);
				if (projects.get(id).filter(p -> p.status() == ProjectStatus.ACTIVE).isPresent()) return id;
			} catch (IllegalArgumentException ignored) { }
		}
		List<ProjectView> active = projects.list(ProjectStatus.ACTIVE);
		if (active.isEmpty()) return null;
		Map<String, String> choices = new LinkedHashMap<>();
		for (ProjectView p : active) choices.put(p.id().toString(), p.name() + "\n설명: " + p.description() + "\n목표: " + p.goal());
		choices.put(NONE, "어느 프로젝트에도 해당하지 않음");
		ChoiceDecision choice = decisions.decide(new Policy<>("inbox.project-choice",
			new ChoiceQuestion("이 항목에 해당하는 프로젝트 하나를 고르시오.", choices)), state, agentId, subject);
		if (NONE.equals(choice.choice()) || choice.probabilities().getOrDefault(choice.choice(), 0.0) < properties.projectThreshold()) return null;
		return active.stream().filter(p -> p.id().toString().equals(choice.choice())).map(ProjectView::id).findFirst().orElse(null);
	}
}
