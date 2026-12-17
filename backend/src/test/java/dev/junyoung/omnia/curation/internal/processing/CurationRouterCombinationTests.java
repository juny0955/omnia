package dev.junyoung.omnia.curation.internal.processing;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.RoutingDecision;
import dev.junyoung.omnia.decision.*;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.project.core.*;

@DisplayName("라우터 판단 조합")
class CurationRouterCombinationTests {
	private final Decisions decisions = mock(Decisions.class);
	private final ProjectReader projects = mock(ProjectReader.class);
	private final UUID id = UUID.randomUUID();
	private final UUID other = UUID.randomUUID();
	private final ProjectView project = new ProjectView(id, "같은 이름", "설명", "목표", null, ProjectStatus.ACTIVE, null, null);
	private final ProjectView second = new ProjectView(other, "같은 이름", "설명2", "목표2", null, ProjectStatus.ACTIVE, null, null);
	private final dev.junyoung.omnia.curation.internal.service.TuningSnapshot tuning = new dev.junyoung.omnia.curation.internal.service.TuningSnapshot(true, 0.3, 0.7, 0.7, 3, 20);
	private final CurationRouter router = new CurationRouter(decisions, projects);

	private ClaimedInbox item(Map<String, Object> metadata) {
		return new ClaimedInbox(UUID.randomUUID(), "제목", "내용", metadata, 1);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private void answers(double knowledge, double projectProbability, String selected, double probability) {
		doAnswer(call -> {
			Policy<?> policy = call.getArgument(0);
			return switch (policy.id()) {
				case "inbox.routing-value" -> new BooleanDecision(0.8);
				case "inbox.domain-knowledge" -> new BooleanDecision(knowledge);
				case "inbox.domain-project" -> new BooleanDecision(projectProbability);
				default -> new ChoiceDecision(selected, Map.of(selected, probability));
			};
		}).when(decisions).decide(any(Policy.class), anyString(), isNull(), any());
	}

	@Test
	@DisplayName("두 도메인과 유효한 힌트를 선택한다")
	void bothAndHint() {
		answers(0.8, 0.8, "해당 없음", 1);
		when(projects.get(id)).thenReturn(Optional.of(project));
		assertThat(router.route(item(Map.of("projectId", id.toString())), null, tuning).targets())
			.containsExactly(CurationRouter.Target.knowledge(), CurationRouter.Target.project(id));
		verify(projects, never()).list(any());
	}

	@Test
	@DisplayName("힌트가 없거나 무효면 활성 프로젝트를 판단한다")
	void invalidHints() {
		answers(0.1, 0.9, id.toString(), 0.7);
		when(projects.list(ProjectStatus.ACTIVE)).thenReturn(List.of(project));
		when(projects.get(id)).thenReturn(Optional.empty());
		when(projects.get(other)).thenReturn(Optional.of(new ProjectView(other, "이름", null, null, null, ProjectStatus.ARCHIVED, null, null)));
		for (Map<String, Object> metadata : List.<Map<String, Object>>of(Map.of(), Map.of("projectId", "invalid"), Map.of("projectId", "1-1-1-1-1"),
			Map.of("projectId", id.toString()), Map.of("projectId", other.toString()))) {
			assertThat(router.route(item(metadata), null, tuning).targets()).containsExactly(CurationRouter.Target.project(id));
		}
		assertThat(router.route(item(null), null, tuning).targets()).containsExactly(CurationRouter.Target.project(id));
	}

	@Test
	@DisplayName("Knowledge만 선택하거나 프로젝트가 빠져도 Knowledge를 남긴다")
	void knowledgeOnly() {
		answers(0.9, 0.1, "해당 없음", 1);
		assertThat(router.route(item(null), null, tuning).targets()).containsExactly(CurationRouter.Target.knowledge());
		answers(0.9, 0.9, "해당 없음", 1);
		when(projects.list(ProjectStatus.ACTIVE)).thenReturn(List.of(project));
		assertThat(router.route(item(null), null, tuning).targets()).containsExactly(CurationRouter.Target.knowledge());
	}

	@Test
	@DisplayName("같은 이름은 UUID로 구분하고 0.7을 허용한다")
	void duplicateNames() {
		answers(0.1, 0.9, other.toString(), 0.7);
		when(projects.list(ProjectStatus.ACTIVE)).thenReturn(List.of(project, second));
		assertThat(router.route(item(null), null, tuning).targets()).containsExactly(CurationRouter.Target.project(other));
	}

	@Test
	@DisplayName("해당 없음과 낮은 확률과 빈 목록은 프로젝트를 제외한다")
	void noProject() {
		when(projects.list(ProjectStatus.ACTIVE)).thenReturn(List.of(project));
		answers(0.1, 0.9, "해당 없음", 1);
		assertThat(router.route(item(null), null, tuning).rejectionReason()).contains("프로젝트");
		answers(0.1, 0.9, id.toString(), 0.699);
		assertThat(router.route(item(null), null, tuning).targets()).isEmpty();
		when(projects.list(ProjectStatus.ACTIVE)).thenReturn(List.of());
		assertThat(router.route(item(null), null, tuning).targets()).isEmpty();
	}

	@Test
	@DisplayName("각 판단 실패는 그대로 전파된다")
	@SuppressWarnings({"unchecked", "rawtypes"})
	void unavailable() {
		when(projects.list(ProjectStatus.ACTIVE)).thenReturn(List.of(project));
		for (String failing : List.of("inbox.routing-value", "inbox.domain-knowledge", "inbox.domain-project", "inbox.project-choice")) {
			DecisionUnavailableException failure = new DecisionUnavailableException("실패", null);
			doAnswer(call -> {
				Policy<?> policy = call.getArgument(0);
				if (policy.id().equals(failing)) throw failure;
				return new BooleanDecision(0.9);
			}).when(decisions).decide(any(Policy.class), anyString(), isNull(), any());
			assertThatThrownBy(() -> router.route(item(null), null, tuning)).isSameAs(failure);
		}
	}
	@Test
	@DisplayName("LLM 반려 사유를 사용한다")
	void llmRejects() {
		var result = router.routeWithLlm(item(null), List.of(project), new RoutingDecision(true, "가치 없음", true, id));
		assertThat(result.targets()).isEmpty();
		assertThat(result.rejectionReason()).isEqualTo("가치 없음");
	}

	@Test
	@DisplayName("LLM이 지식과 프로젝트를 각각 또는 함께 선택한다")
	void llmSelectsDomains() {
		assertThat(router.routeWithLlm(item(null), List.of(project), new RoutingDecision(false, null, true, null)).targets())
			.containsExactly(CurationRouter.Target.knowledge());
		assertThat(router.routeWithLlm(item(null), List.of(project), new RoutingDecision(false, null, false, id)).targets())
			.containsExactly(CurationRouter.Target.project(id));
		assertThat(router.routeWithLlm(item(null), List.of(project), new RoutingDecision(false, null, true, id)).targets())
			.containsExactly(CurationRouter.Target.knowledge(), CurationRouter.Target.project(id));
	}

	@Test
	@DisplayName("유효한 힌트가 LLM의 프로젝트 선택보다 우선한다")
	void llmHonorsHint() {
		assertThat(router.routeWithLlm(item(Map.of("projectId", id.toString())), List.of(project, second),
			new RoutingDecision(false, null, true, other)).targets())
			.containsExactly(CurationRouter.Target.knowledge(), CurationRouter.Target.project(id));
	}

	@Test
	@DisplayName("목록 밖 프로젝트와 대상 없음은 반려한다")
	void llmRejectsMissingTarget() {
		for (UUID selected : java.util.Arrays.asList(null, other)) {
			var result = router.routeWithLlm(item(null), List.of(project), new RoutingDecision(false, null, false, selected));
			assertThat(result.targets()).isEmpty();
			assertThat(result.rejectionReason()).isEqualTo("어느 도메인도 아님");
		}
	}

}
