package dev.junyoung.omnia.curation.internal.executor;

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
			public Proposal propose(ProposalRequest request) throws Exception {
				return BuiltinExecutor.this.propose(client, request);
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
				return proposeProject(client, request);
			}
		};
	}

	private ProjectProposal proposeProject(ChatClient client, ProjectProposalRequest request) throws Exception {
		ProjectReadTools tools = new ProjectReadTools(projectDocuments, request.projectId(), toolLimits);
		Future<ResponseEntity<ChatResponse, ProjectDecision>> call = curationItemExecutor.submit(() -> client.prompt()
			.system(s -> s.text("{systemPrompt}").param("systemPrompt", request.systemPrompt()))
			.user(u -> u.text("{item}").param("item", ItemPrompt.render(request.item(), UUID.randomUUID())))
			.tools(tools)
			.call()
			.responseEntity(ProjectDecision.class));
		ResponseEntity<ChatResponse, ProjectDecision> response;
		try {
			response = call.get(request.timeout().toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			call.cancel(true);
			throw new IllegalStateException("항목 처리 제한 시간(" + request.timeout().toSeconds() + "초)을 넘었다", e);
		} catch (ExecutionException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
		Usage usage = response.response() == null ? null : response.response().getMetadata().getUsage();
		return new ProjectProposal(response.entity(), tools.readVersions(), tools.truncatedDocumentIds(),
			usage == null ? null : usage.getPromptTokens(), usage == null ? null : usage.getCompletionTokens());
	}

	private Proposal propose(ChatClient client, ProposalRequest request) throws Exception {
		KnowledgeReadTools tools = new KnowledgeReadTools(knowledge, toolLimits);
		// 본문과 프롬프트의 중괄호가 템플릿 변수로 해석되지 않도록 매개변수로 넘긴다.
		Future<ResponseEntity<ChatResponse, CurationDecision>> call = curationItemExecutor.submit(() -> client.prompt()
			.system(s -> s.text("{systemPrompt}").param("systemPrompt", request.systemPrompt()))
			.user(u -> u.text("{item}").param("item", ItemPrompt.render(request.item(), UUID.randomUUID())))
			.tools(tools)
			.call()
			.responseEntity(CurationDecision.class));
		ResponseEntity<ChatResponse, CurationDecision> response;
		try {
			response = call.get(request.timeout().toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			call.cancel(true);
			throw new IllegalStateException("항목 처리 제한 시간(" + request.timeout().toSeconds() + "초)을 넘었다", e);
		} catch (ExecutionException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
		Usage usage = response.response() == null ? null : response.response().getMetadata().getUsage();
		return new Proposal(response.entity(), tools.readDocumentIds(), tools.truncatedDocumentIds(),
			usage == null ? null : usage.getPromptTokens(), usage == null ? null : usage.getCompletionTokens());
	}
}
