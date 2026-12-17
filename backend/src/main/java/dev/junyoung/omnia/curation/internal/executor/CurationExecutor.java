package dev.junyoung.omnia.curation.internal.executor;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.project.core.ProjectView;

/**
 * Inbox 항목 하나를 정리해 결정을 제안하는 실행 주체. 제안만 돌려주고, 선점·가치 판단·검증·반영·이력은
 * 누가 실행하든 Omnia가 공통으로 한다.
 */
public interface CurationExecutor {

	/**
	 * 실행 하나를 준비한다. 모델을 쓸 수 없는 등 실행할 수 없으면 항목을 선점하기 전에 예외를 던진다.
	 *
	 * @param llmModelId 내장 실행이 호출할 모델
	 */
	Session open(UUID llmModelId) throws Exception;

	ProjectSession openProject(UUID llmModelId) throws Exception;

	interface ProjectSession {
		String model();

		ProjectProposal propose(ProjectProposalRequest request) throws Exception;
	}

	record ProjectProposalRequest(ClaimedInbox item, UUID projectId, String systemPrompt, Duration timeout) {
	}

	record ProjectProposal(ProjectDecision decision, Map<UUID, Integer> readVersions,
		Set<UUID> truncatedDocumentIds, Integer inputTokens, Integer outputTokens) {
		public ProjectProposal {
			readVersions = Map.copyOf(readVersions);
			truncatedDocumentIds = Set.copyOf(truncatedDocumentIds);
		}
	}

	interface Session {

		/** 이 실행이 쓰는 모델의 식별자. 실행 이력에 남기며, 알 수 없는 실행 주체는 null이다. */
		String model();

		RoutingProposal route(RoutingRequest request) throws Exception;

		/** 시간 안에 제안을 얻지 못하거나 응답을 만들지 못하면 예외를 던진다. */
		Proposal propose(ProposalRequest request) throws Exception;
	}

	record RoutingRequest(ClaimedInbox item, List<ProjectView> projects, Duration timeout) { }

	record RoutingDecision(boolean reject, String reason, boolean knowledge, UUID projectId) { }

	record RoutingProposal(RoutingDecision decision, Integer inputTokens, Integer outputTokens) { }

	/** systemPrompt는 고정 부분과 도메인별 지침을 합친 것이다. */
	record ProposalRequest(ClaimedInbox item, String systemPrompt, Duration timeout) {
	}

	/**
	 * 제안한 결정과, 검증에 쓰는 "읽은 문서 id"·"잘린 문서 id", 사용량. 토큰은 모르면 null이다.
	 */
	record Proposal(CurationDecision decision, Set<UUID> readDocumentIds, Set<UUID> truncatedDocumentIds,
		Integer inputTokens, Integer outputTokens) {

		public Proposal {
			readDocumentIds = Set.copyOf(readDocumentIds);
			truncatedDocumentIds = Set.copyOf(truncatedDocumentIds);
		}
	}
}
