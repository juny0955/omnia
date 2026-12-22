package dev.junyoung.omnia.curation.internal.executor;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.llm.models.LlmModels;
import dev.junyoung.omnia.project.document.ProjectDocumentReader;
import lombok.RequiredArgsConstructor;

/** Omnia가 등록된 모델의 LLM API를 직접 호출해 정리하는 내장 실행. 지식은 읽기 도구로만 읽는다. */
@Component
@RequiredArgsConstructor
public class BuiltinExecutor implements CurationExecutor {

	private final LlmModels llmModels;
	private final KnowledgeReader knowledge;
	private final ProjectDocumentReader projectDocuments;
	private final ToolLimits toolLimits;
	private final ExecutorService curationItemExecutor;
	private final ModelCallLock modelCallLock;

	private static final String ROUTING_PROMPT = """
		보존 가치가 낮으면 반려한다. 일반 지식이면 knowledge를 선택한다.
		특정 프로젝트의 설계·결정·진행이면 해당 프로젝트 id를 선택한다. 확실하지 않으면 projectId는 null이다.
		""";

	@Override
	public Session open(UUID llmModelId) {
		ChatClient client = llmModels.chatClient(llmModelId);
		String model = llmModels.modelIdentifier(llmModelId);
		return new Session() {
			@Override
			public String model() {
				return model;
			}

			@Override
			public RoutingProposal route(RoutingRequest request) throws Exception {
				String projects = request.projects().stream().map(p -> "id: " + p.id() + "\n이름: " + p.name()
					+ "\n설명: " + p.description() + "\n목표: " + p.goal()).collect(java.util.stream.Collectors.joining("\n\n"));
				ResponseEntity<ChatResponse, RoutingDecision> response = call(llmModelId, client, request.item(),
					ROUTING_PROMPT + "\n활성 프로젝트 목록:\n" + projects, request.timeout(), null, RoutingDecision.class);
				Usage usage = response.response() == null ? null : response.response().getMetadata().getUsage();
				return new RoutingProposal(response.entity(), usage == null ? null : usage.getPromptTokens(),
					usage == null ? null : usage.getCompletionTokens());
			}

			@Override
			public Proposal propose(ProposalRequest request) throws Exception {
				return BuiltinExecutor.this.propose(llmModelId, client, request);
			}
		};
	}

	@Override
	public ProjectSession openProject(UUID llmModelId) {
		ChatClient client = llmModels.chatClient(llmModelId);
		String model = llmModels.modelIdentifier(llmModelId);
		return new ProjectSession() {
			@Override
			public String model() {
				return model;
			}

			@Override
			public ProjectProposal propose(ProjectProposalRequest request) throws Exception {
				return proposeProject(llmModelId, client, request);
			}
		};
	}

	private ProjectProposal proposeProject(UUID modelId, ChatClient client, ProjectProposalRequest request) throws Exception {
		ProjectReadTools tools = new ProjectReadTools(projectDocuments, request.projectId(), toolLimits);
		ResponseEntity<ChatResponse, ProjectDecision> response = call(modelId, client, request.item(), request.systemPrompt(),
			request.timeout(), tools, ProjectDecision.class);
		Usage usage = response.response() == null ? null : response.response().getMetadata().getUsage();
		return new ProjectProposal(response.entity(), tools.readVersions(), tools.truncatedDocumentIds(),
			usage == null ? null : usage.getPromptTokens(), usage == null ? null : usage.getCompletionTokens());
	}

	private Proposal propose(UUID modelId, ChatClient client, ProposalRequest request) throws Exception {
		KnowledgeReadTools tools = new KnowledgeReadTools(knowledge, toolLimits);
		ResponseEntity<ChatResponse, CurationDecision> response = call(modelId, client, request.item(), request.systemPrompt(),
			request.timeout(), tools, CurationDecision.class);
		Usage usage = response.response() == null ? null : response.response().getMetadata().getUsage();
		return new Proposal(response.entity(), tools.readDocumentIds(), tools.truncatedDocumentIds(),
			usage == null ? null : usage.getPromptTokens(), usage == null ? null : usage.getCompletionTokens());
	}

	private <T> ResponseEntity<ChatResponse, T> call(UUID modelId, ChatClient client, ClaimedInbox item, String systemPrompt,
		Duration timeout, Object tools, Class<T> resultType) throws Exception {
		// 본문과 프롬프트의 중괄호가 템플릿 변수로 해석되지 않도록 매개변수로 넘긴다.
		Future<ResponseEntity<ChatResponse, T>> call = curationItemExecutor.submit(() -> modelCallLock.call(modelId, timeout, () -> {
			var request = client.prompt()
				.system(s -> s.text("{systemPrompt}").param("systemPrompt", systemPrompt))
				.user(u -> u.text("{item}").param("item", ItemPrompt.render(item, UUID.randomUUID())));
			if (tools != null) request = request.tools(tools);
			return request.call().responseEntity(resultType);
		}));
		try {
			return call.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
		} catch (TimeoutException e) {
			call.cancel(true);
			throw new IllegalStateException("항목 처리 제한 시간을 넘었다", e);
		} catch (InterruptedException e) {
			call.cancel(true);
			Thread.currentThread().interrupt();
			throw e;
		} catch (ExecutionException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
	}
}
