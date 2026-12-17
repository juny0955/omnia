package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.history.CurationRunDetail;
import dev.junyoung.omnia.curation.history.CurationRunHistory;
import dev.junyoung.omnia.curation.history.CurationRunInstruction;
import dev.junyoung.omnia.curation.internal.executor.CurationDecision;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.ProjectProposal;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.Proposal;
import dev.junyoung.omnia.curation.internal.executor.ProjectDecision;
import dev.junyoung.omnia.curation.internal.model.SystemAgent;
import dev.junyoung.omnia.curation.internal.model.TriggerType;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.decision.Decisions;
import dev.junyoung.omnia.decision.Policy;
import dev.junyoung.omnia.decision.Subject;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ProcessingOperation;
import dev.junyoung.omnia.ingestion.processing.ProcessingResult;
import dev.junyoung.omnia.ingestion.query.InboxQuery;
import dev.junyoung.omnia.ingestion.submission.InboxSubmission;
import dev.junyoung.omnia.ingestion.submission.InboxSubmitCommand;
import dev.junyoung.omnia.project.document.CreateProjectDocumentCommand;
import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentReader;
import dev.junyoung.omnia.project.document.ProjectDocumentWriter;
import dev.junyoung.omnia.project.document.UpdateProjectDocumentCommand;

@ApplicationModuleTest(mode = BootstrapMode.ALL_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@DisplayName("도메인별 큐레이션 통합 처리")
class DomainCurationTests {

	@Autowired
	CurationRunner runner;

	@Autowired
	CurationRunHistory runs;

	@Autowired
	InstructionService instructions;

	@Autowired
	InboxSubmission submission;

	@Autowired
	InboxQuery inbox;

	@Autowired
	ProjectDocumentWriter documents;

	@Autowired
	ProjectDocumentReader documentReader;

	@Autowired
	JdbcClient jdbc;

	@MockitoBean
	Decisions decisions;

	@MockitoBean
	dev.junyoung.omnia.decision.internal.settings.DecisionSettingsService decisionSettings;

	@MockitoBean
	CurationExecutor executor;

	CurationExecutor.Session knowledge;
	CurationExecutor.ProjectSession project;
	UUID modelId;
	String title;
	List<UUID> submitted;
	UUID projectId;
	int knowledgeVersion;
	int projectVersion;

	@BeforeEach
	void setUp() throws Exception {
		when(decisionSettings.enabled()).thenReturn(true);
		knowledge = mock(CurationExecutor.Session.class);
		project = mock(CurationExecutor.ProjectSession.class);
		modelId = UUID.randomUUID();
		title = "정리 문서 " + UUID.randomUUID();
		submitted = new ArrayList<>();
		projectId = jdbc.sql("insert into project.project (name) values (?) returning id")
			.param(title).query(UUID.class).single();
		jdbc.sql("""
			update curation.setting set enabled = true, decision_enabled = true, llm_model_id = ?, max_items_per_run = 1, item_timeout_seconds = 5
			""").param(modelId).update();
		knowledgeVersion = instructions.update(InstructionDomain.KNOWLEDGE, "Knowledge 실행 지침").version();
		projectVersion = instructions.update(InstructionDomain.PROJECT, "Project 실행 지침").version();
		when(executor.open(modelId)).thenReturn(knowledge);
		when(executor.openProject(modelId)).thenReturn(project);
		when(knowledge.model()).thenReturn("test-model");
		when(knowledge.propose(any())).thenReturn(knowledgeCreate());
		when(project.propose(any())).thenReturn(projectCreate());
		route(true, true);
	}

	@AfterEach
	void clearQueue() {
		for (UUID id : submitted) {
			jdbc.sql("delete from ingestion.inbox where id = ?").param(id).update();
		}
	}

	@Test
	@DisplayName("Knowledge만 정리하고 사용한 지침만 기록한다")
	void knowledgeOnly() throws Exception {
		route(true, false);
		UUID id = submit();

		var run = run();

		assertCompleted(id, "knowledge:CREATE");
		assertThat(knowledgeCount()).isEqualTo(1);
		assertThat(documentReader.list(projectId, null)).isEmpty();
		assertThat(run.instructions()).containsExactly(new CurationRunInstruction("KNOWLEDGE", knowledgeVersion));
		assertThat(run.run().model()).isEqualTo("test-model");
		verify(project, never()).propose(any());
	}

	@Test
	@DisplayName("Project만 정리하고 Activity에 시스템 에이전트를 남긴다")
	void projectOnly() throws Exception {
		route(false, true);
		UUID id = submit();

		var run = run();

		assertCompleted(id, "project:CREATE");
		assertThat(knowledgeCount()).isZero();
		assertThat(documentReader.list(projectId, null)).hasSize(1);
		assertThat(jdbc.sql("select agent_id from project.activity where project_id = ? and action = 'CREATED'")
			.param(projectId).query(UUID.class).single()).isEqualTo(SystemAgent.ID);
		assertThat(run.instructions()).containsExactly(new CurationRunInstruction("PROJECT", projectVersion));
		verify(knowledge, never()).propose(any());
	}

	@Test
	@DisplayName("두 도메인은 고정한 지침과 남은 시간으로 호출하고 토큰을 합산한다")
	void bothDomains() throws Exception {
		jdbc.sql("update curation.setting set max_items_per_run = 2").update();
		UUID first = submit();
		UUID second = submit();
		var knowledgeTimeouts = new ArrayList<Duration>();
		when(knowledge.propose(any())).thenAnswer(invocation -> {
			CurationExecutor.ProposalRequest request = invocation.getArgument(0);
			assertThat(request.systemPrompt()).contains("Knowledge 실행 지침", "다른 도메인도 따로 정리");
			knowledgeTimeouts.add(request.timeout());
			instructions.update(InstructionDomain.PROJECT, "실행 중 바뀐 지침");
			Thread.sleep(50);
			return knowledgeCreate();
		});
		when(project.propose(any())).thenAnswer(invocation -> {
			CurationExecutor.ProjectProposalRequest request = invocation.getArgument(0);
			assertThat(request.projectId()).isEqualTo(projectId);
			assertThat(request.systemPrompt()).contains("Project 실행 지침", "다른 도메인도 따로 정리")
				.doesNotContain("실행 중 바뀐 지침");
			assertThat(request.timeout()).isLessThan(knowledgeTimeouts.getLast().minusMillis(40));
			return projectCreate();
		});

		var run = run();

		assertCompleted(first, "knowledge:CREATE", "project:CREATE");
		assertCompleted(second, "knowledge:CREATE", "project:CREATE");
		assertThat(run.instructions()).containsExactlyInAnyOrder(
			new CurationRunInstruction("KNOWLEDGE", knowledgeVersion), new CurationRunInstruction("PROJECT", projectVersion));
		assertThat(run.items()).hasSize(2).allSatisfy(item -> {
			assertThat(item.inputTokens()).isEqualTo(37);
			assertThat(item.outputTokens()).isEqualTo(11);
		});
	}

	@Test
	@DisplayName("라우터가 반려하면 LLM 호출과 지침 이력 없이 반려한다")
	void routerRejection() throws Exception {
		doReturn(new BooleanDecision(0.05)).when(decisions).decide(any(), anyString(), any(), any());
		UUID id = submit();

		var run = run();

		assertRejected(id, "보존 가치 낮음");
		assertThat(run.instructions()).isEmpty();
		verify(knowledge, never()).propose(any());
		verify(project, never()).propose(any());
	}

	@Test
	@DisplayName("한쪽이 반려하면 다른 쪽만 저장하고 완료한다")
	void oneRejection() throws Exception {
		when(knowledge.propose(any())).thenReturn(knowledgeReject());
		UUID id = submit();

		run();

		assertCompleted(id, "project:CREATE");
		assertThat(knowledgeCount()).isZero();
	}

	@Test
	@DisplayName("두 도메인이 모두 반려하면 사유를 합친다")
	void bothRejected() throws Exception {
		when(knowledge.propose(any())).thenReturn(knowledgeReject());
		when(project.propose(any())).thenReturn(new ProjectProposal(
			new ProjectDecision(ProjectDecision.Action.REJECT, "프로젝트에 이미 있음", List.of()), Map.of(), Set.of(), null, 6));
		UUID id = submit();

		run();

		assertRejected(id, "지식에 이미 있음", "프로젝트에 이미 있음");
		assertThat(knowledgeCount()).isZero();
		assertThat(documentReader.list(projectId, null)).isEmpty();
	}

	@Test
	@DisplayName("두 번째 LLM 호출이 실패하면 저장 없이 시도를 쓰고 앞선 토큰을 남긴다")
	void secondCallFails() throws Exception {
		when(project.propose(any())).thenThrow(new DecisionUnavailableException("LLM 오류", null));
		UUID id = submit();

		var run = run();

		assertPendingFailure(id, "LLM 오류");
		assertThat(run.run().status()).isEqualTo("SUCCEEDED");
		assertThat(documentReader.list(projectId, null)).isEmpty();
		assertThat(run.items()).singleElement().satisfies(item -> {
			assertThat(item.inputTokens()).isEqualTo(25);
			assertThat(item.outputTokens()).isEqualTo(11);
		});
	}

	@Test
	@DisplayName("Project 버전 충돌은 두 도메인 쓰기를 롤백하고 다음 시도에서 최신 버전을 반영한다")
	void conflictRollsBackAndRetries() throws Exception {
		UUID id = submit();
		UUID doc = documents.create(new CreateProjectDocumentCommand(projectId, "원본", "처음", DocumentType.NOTE, null)).id();
		when(project.propose(any())).thenAnswer(invocation -> {
			int version = documentReader.get(doc).orElseThrow().version();
			if (version == 1) {
				documents.update(new UpdateProjectDocumentCommand(doc, version, null, "동시 수정", null, null));
			}
			var create = new ProjectDecision.Change(ProjectDecision.ChangeType.CREATE, null, title, "새 문서", DocumentType.NOTE);
			var update = new ProjectDecision.Change(ProjectDecision.ChangeType.UPDATE, doc, null, "정리 본문", null);
			return new ProjectProposal(new ProjectDecision(ProjectDecision.Action.COMPLETE, null, List.of(create, update)),
				Map.of(doc, version), Set.of(), 12, null);
		});

		run();

		assertPendingFailure(id, "ProjectDocumentVersionConflictException");
		assertThat(documentReader.list(projectId, null)).hasSize(1);
		assertThat(documentReader.get(doc).orElseThrow().body()).isEqualTo("동시 수정");
		assertThat(jdbc.sql("select count(*) from project.activity where project_id = ? and agent_id = ?")
			.params(projectId, SystemAgent.ID).query(Integer.class).single()).isZero();

		run();

		assertCompleted(id, "knowledge:CREATE", "project:CREATE", "project:UPDATE");
		assertThat(inbox.get(id).summary().attemptCount()).isEqualTo(2);
		assertThat(documentReader.get(doc).orElseThrow().version()).isEqualTo(3);
		assertThat(documentReader.get(doc).orElseThrow().body()).isEqualTo("정리 본문");
		assertThat(knowledgeCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("Project 문서의 값이 같으면 UNCHANGED로 기록한다")
	void unchangedProjectDocument() throws Exception {
		route(false, true);
		UUID id = submit();
		UUID doc = documents.create(new CreateProjectDocumentCommand(projectId, title, "본문", DocumentType.NOTE, null)).id();
		var update = new ProjectDecision.Change(ProjectDecision.ChangeType.UPDATE, doc, title, null, null);
		when(project.propose(any())).thenReturn(new ProjectProposal(
			new ProjectDecision(ProjectDecision.Action.COMPLETE, null, List.of(update)), Map.of(doc, 1), Set.of(), null, null));

		run();

		assertCompleted(id, "project:UNCHANGED");
		assertThat(inbox.get(id).history().getLast().results()).containsExactly(
			new ProcessingResult("project", "document", doc, ProcessingOperation.UNCHANGED));
		assertThat(documentReader.get(doc).orElseThrow().version()).isEqualTo(1);
	}

	@Test
	@DisplayName("Jev 실패는 시도를 유지하고 이전 항목 이력을 남긴 채 실행을 중단한다")
	void jevFailureStopsRun() throws Exception {
		route(true, false);
		jdbc.sql("update curation.setting set max_items_per_run = 3").update();
		UUID first = submit();
		UUID failed = submit();
		UUID next = submit();
		jdbc.sql("update ingestion.inbox set attempt_count = 1 where id = ?").param(failed).update();
		doThrow(new DecisionUnavailableException("판단 응답 없음", null)).when(decisions)
			.decide(any(), anyString(), any(), eq(new Subject("inbox", failed)));

		var run = run();

		assertCompleted(first, "knowledge:CREATE");
		assertThat(inbox.get(failed).summary().status()).isEqualTo(InboxStatus.PENDING);
		assertThat(inbox.get(failed).summary().attemptCount()).isEqualTo(1);
		assertThat(inbox.get(failed).history()).isEmpty();
		assertThat(inbox.get(next).summary().attemptCount()).isZero();
		assertThat(run.items()).extracting(item -> item.inboxId()).containsExactly(first, failed);
		assertThat(run.run().status()).isEqualTo("FAILED");
		assertThat(run.run().errorMessage()).contains("Jev 판단 실패", "판단 응답 없음");
	}

	private void route(boolean toKnowledge, boolean toProject) {
		doAnswer(invocation -> {
			Policy<?> policy = invocation.getArgument(0);
			return switch (policy.id()) {
				case "inbox.routing-value" -> new BooleanDecision(0.9);
				case "inbox.domain-knowledge" -> new BooleanDecision(toKnowledge ? 0.9 : 0.1);
				case "inbox.domain-project" -> new BooleanDecision(toProject ? 0.9 : 0.1);
				default -> throw new AssertionError(policy.id());
			};
		}).when(decisions).decide(any(), anyString(), any(), any());
	}

	private UUID submit() {
		UUID id = submission.submit(new InboxSubmitCommand(title, "원문", Map.of("projectId", projectId.toString()), SystemAgent.ID));
		submitted.add(id);
		return id;
	}

	private CurationRunDetail run() {
		return runs.get(runner.run(TriggerType.MANUAL).runId());
	}

	private Proposal knowledgeCreate() {
		var create = new CurationDecision.Change(CurationDecision.ChangeType.CREATE, null, null, title, "요약", "본문",
			null, List.of(title), null, null, null, null, null, null);
		return new Proposal(new CurationDecision(CurationDecision.Action.COMPLETE, null, List.of(create)),
			Set.of(), Set.of(), 25, 11);
	}

	private Proposal knowledgeReject() {
		return new Proposal(new CurationDecision(CurationDecision.Action.REJECT, "지식에 이미 있음", List.of()),
			Set.of(), Set.of(), 25, 11);
	}

	private ProjectProposal projectCreate() {
		var create = new ProjectDecision.Change(ProjectDecision.ChangeType.CREATE, null, title, "본문", DocumentType.NOTE);
		return new ProjectProposal(new ProjectDecision(ProjectDecision.Action.COMPLETE, null, List.of(create)),
			Map.of(), Set.of(), 12, null);
	}

	private int knowledgeCount() {
		return jdbc.sql("select count(*) from knowledge.document where title = ?").param(title).query(Integer.class).single();
	}

	private void assertCompleted(UUID id, String... results) {
		var detail = inbox.get(id);
		assertThat(detail.summary().status()).isEqualTo(InboxStatus.COMPLETED);
		assertThat(detail.history().getLast().results())
			.allSatisfy(result -> assertThat(result.targetType()).isEqualTo("document"))
			.extracting(result -> result.targetDomain() + ":" + result.operation()).containsExactlyInAnyOrder(results);
	}

	private void assertRejected(UUID id, String... reasons) {
		var detail = inbox.get(id);
		assertThat(detail.summary().status()).isEqualTo(InboxStatus.REJECTED);
		assertThat(detail.history().getLast().reason()).contains(reasons);
	}

	private void assertPendingFailure(UUID id, String message) {
		var detail = inbox.get(id);
		assertThat(detail.summary().status()).isEqualTo(InboxStatus.PENDING);
		assertThat(detail.summary().attemptCount()).isEqualTo(1);
		assertThat(detail.history()).singleElement().satisfies(history -> {
			assertThat(history.errorMessage()).contains(message);
			assertThat(history.results()).isEmpty();
		});
		assertThat(knowledgeCount()).isZero();
	}
}
