package dev.junyoung.omnia.mcp.memory;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectWriter;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("메모리 제안 MCP 도구")
class MemoryProposalToolTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String CONTENT = "$.result.structuredContent";

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Autowired
	Machines machines;

	@Autowired
	MemoryService memory;

	@Autowired
	dev.junyoung.omnia.memory.ProposalService proposals;

	@Autowired
	dev.junyoung.omnia.memory.MaintenanceService maintenance;

	@Autowired
	ProjectWriter projects;

	UUID projectA;
	UUID projectB;
	Agent reviewer;

	@BeforeEach
	void setUp() {
		projectA = projects.create(new CreateProjectCommand("A", null, null, null)).id();
		projectB = projects.create(new CreateProjectCommand("B", null, null, null)).id();
		reviewer = agent(Set.of(Permission.MEMORY_READ, Permission.MEMORY_REVIEW, Permission.PROJECT_READ));
	}

	@Test
	@DisplayName("전역 제안은 null scopeKey·before와 프로젝트 근거만 담아 조회된다")
	void listAndGetKeepNullsAndFilterEvidence() throws Exception {
		UUID own = memory.observe(new ExperienceView(null, "FAILURE", "배포", "스테이징 누락", null, projectA, null, null));
		UUID foreign = memory.observe(new ExperienceView(null, "FAILURE", "배포", "다른 프로젝트", null, projectB, null, null));
		dev.junyoung.omnia.memory.ProposalView candidate = candidate("GLOBAL", null, List.of(own, foreign));

		success(reviewer, "memory_proposal_list", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".proposals.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".proposals[0].id").value(candidate.id().toString()))
			.andExpect(jsonPath(CONTENT + ".proposals[0].scopeKey").value(nullValue()))
			.andExpect(jsonPath(CONTENT + ".proposals[0].before").value(nullValue()));
		success(reviewer, "memory_proposal_get", Map.of("projectId", projectA, "id", candidate.id()))
			.andExpect(jsonPath(CONTENT + ".version").value(candidate.version()))
			.andExpect(jsonPath(CONTENT + ".action").value("CREATE"))
			.andExpect(jsonPath(CONTENT + ".reviewUrl").value("/memory?proposal=" + candidate.id()))
			.andExpect(jsonPath(CONTENT + ".evidence.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".evidence[0].id").value(own.toString()))
			.andExpect(jsonPath(CONTENT + ".evidence[0].feedback").value(nullValue()))
			.andExpect(jsonPath(CONTENT + ".evidence[0].taskId").value(nullValue()));
	}

	@Test
	@DisplayName("수정은 범위를 유지하고 새 version을 돌려주며 오래된 version은 거부한다")
	void reviseKeepsScopeAndRejectsStale() throws Exception {
		dev.junyoung.omnia.memory.ProposalView candidate = candidate("PROJECT", projectA.toString(), List.of());

		success(reviewer, "memory_proposal_revise", Map.of("projectId", projectA, "id", candidate.id(),
			"version", candidate.version(), "title", "새 제목", "content", "새 본문"))
			.andExpect(jsonPath(CONTENT + ".title").value("새 제목"))
			.andExpect(jsonPath(CONTENT + ".scope").value("PROJECT"))
			.andExpect(jsonPath(CONTENT + ".scopeKey").value(projectA.toString()))
			.andExpect(jsonPath(CONTENT + ".version").value(candidate.version() + 1));
		failure(reviewer, "memory_proposal_revise", Map.of("projectId", projectA, "id", candidate.id(),
			"version", candidate.version(), "title", "t", "content", "c"));
	}

	@Test
	@DisplayName("승인·거절 의사는 확인만 하고 제안을 확정하지 않으며 오래된 version은 거부한다")
	void reviewEchoesIntentOnly() throws Exception {
		var candidate = candidate("GLOBAL", null, List.of());
		Map<String, Object> args = Map.of("projectId", projectA, "id", candidate.id(), "version", candidate.version(),
			"action", "APPROVE");

		success(reviewer, "memory_proposal_review", args)
			.andExpect(jsonPath(CONTENT + ".finalized").value(false))
			.andExpect(jsonPath(CONTENT + ".intent").value("APPROVE"))
			.andExpect(jsonPath(CONTENT + ".proposal.status").value("PENDING"))
			.andExpect(jsonPath(CONTENT + ".proposal.scopeKey").value(nullValue()))
			.andExpect(jsonPath(CONTENT + ".reviewUrl").value("/memory?proposal=" + candidate.id()));
		org.assertj.core.api.Assertions.assertThat(proposals.get(candidate.id()).status()).isEqualTo("PENDING");
		org.assertj.core.api.Assertions.assertThat(memory.list()).isEmpty();

		failure(reviewer, "memory_proposal_review", Map.of("projectId", projectA, "id", candidate.id(),
			"version", candidate.version() + 1, "action", "APPROVE"));
		failure(reviewer, "memory_proposal_review", Map.of("projectId", projectA, "id", candidate.id(),
			"version", candidate.version(), "action", "ARCHIVE"));
		failure(reviewer, "memory_proposal_review", Map.of("projectId", projectA, "id", UUID.randomUUID(),
			"version", 1, "action", "REJECT"))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("제안을 찾을 수 없다")));
	}

	@Test
	@DisplayName("다른 범위의 제안은 목록에 없고 조회·수정·의사 확인이 모두 거부된다")
	void crossScopeIsHidden() throws Exception {
		var other = candidate("PROJECT", projectB.toString(), List.of());
		var mine = candidate("PROJECT", projectA.toString(), List.of());
		var otherMachine = candidate("MACHINE", machines.create("other-" + UUID.randomUUID(), null).toString(), List.of());

		success(reviewer, "memory_proposal_list", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".proposals.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".proposals[0].id").value(mine.id().toString()));
		for (var hidden : List.of(other, otherMachine)) {
			failure(reviewer, "memory_proposal_get", Map.of("projectId", projectA, "id", hidden.id()));
			failure(reviewer, "memory_proposal_revise", Map.of("projectId", projectA, "id", hidden.id(),
				"version", hidden.version(), "title", "t", "content", "c"));
			failure(reviewer, "memory_proposal_review", Map.of("projectId", projectA, "id", hidden.id(),
				"version", hidden.version(), "action", "REJECT"));
		}
	}

	@Test
	@DisplayName("memory:review나 project:read가 없으면 모든 제안 도구가 거부한다")
	void deniesWithoutPermissions() throws Exception {
		dev.junyoung.omnia.memory.ProposalView candidate = candidate("GLOBAL", null, List.of());
		Map<String, Object> id = Map.of("projectId", projectA, "id", candidate.id());
		Map<String, Object> revise = Map.of("projectId", projectA, "id", candidate.id(), "version", candidate.version(),
			"title", "t", "content", "c");

		for (Set<Permission> permissions : List.of(
			Set.of(Permission.MEMORY_READ, Permission.PROJECT_READ),
			Set.of(Permission.MEMORY_REVIEW, Permission.PROJECT_READ),
			Set.of(Permission.MEMORY_READ, Permission.MEMORY_REVIEW))) {
			Agent denied = agent(permissions);
			failure(denied, "memory_proposal_list", Map.of("projectId", projectA));
			failure(denied, "memory_proposal_get", id);
			failure(denied, "memory_proposal_revise", revise);
			failure(denied, "memory_proposal_review", Map.of("projectId", projectA, "id", candidate.id(),
				"version", candidate.version(), "action", "APPROVE"));
		}
		failure(reviewer, "memory_proposal_list", Map.of("projectId", UUID.randomUUID()));
	}

	@Test
	@DisplayName("project_context의 제안 안내는 프로젝트마다 한 번만 새 건수로 센다")
	void noticeIsAnnouncedOncePerProject() throws Exception {
		candidate("GLOBAL", null, List.of());

		success(reviewer, "project_context", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".memoryProposals.newCount").value(1))
			.andExpect(jsonPath(CONTENT + ".memoryProposals.pendingByType.CREATE").value(1));
		success(reviewer, "project_context", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".memoryProposals.newCount").value(0));
		success(reviewer, "project_context", Map.of("projectId", projectB))
			.andExpect(jsonPath(CONTENT + ".memoryProposals.newCount").value(1));
	}

	@Test
	@DisplayName("같은 범위의 유지보수 제안만 보이고 기준 version이 지난 제안·다른 범위는 숨기며 유형별로 센다")
	void maintenanceVisibility() throws Exception {
		MemoryView own = active("PROJECT", projectA.toString());
		MemoryView global = active("GLOBAL", null);
		MemoryView foreign = active("PROJECT", projectB.toString());
		MemoryView moved = active("PROJECT", projectA.toString());
		var archive = maintenance("ARCHIVE", own, null);
		var edit = maintenance("EDIT", global, new MemoryDraft("고침", "본문2", "GLOBAL", null));
		maintenanceHidden.add(maintenance("ARCHIVE", foreign, null).id());
		maintenanceHidden.add(maintenance("SUSPEND", moved, null).id());
		memory.change(moved.id(), moved.version(), "EDIT", new MemoryDraft("옮김", "본문", "PROJECT", projectA.toString()));

		success(reviewer, "memory_proposal_list", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".proposals.length()").value(2))
			.andExpect(jsonPath(CONTENT + ".proposals[?(@.id=='" + archive.id() + "')].action").value("ARCHIVE"))
			.andExpect(jsonPath(CONTENT + ".proposals[?(@.id=='" + edit.id() + "')].action").value("EDIT"));
		success(reviewer, "memory_proposal_get", Map.of("projectId", projectA, "id", archive.id()))
			.andExpect(jsonPath(CONTENT + ".before").value(containsString(own.id().toString())));
		failure(reviewer, "memory_proposal_revise", Map.of("projectId", projectA, "id", edit.id(),
			"version", edit.version(), "title", "t", "content", "c"));
		success(reviewer, "project_context", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".memoryProposals.pendingByType.ARCHIVE").value(1))
			.andExpect(jsonPath(CONTENT + ".memoryProposals.pendingByType.EDIT").value(1))
			.andExpect(jsonPath(CONTENT + ".memoryProposals.pendingByType.SUSPEND").doesNotExist());
		for (var hidden : maintenanceHidden) {
			failure(reviewer, "memory_proposal_get", Map.of("projectId", projectA, "id", hidden));
		}
	}

	@Test
	@DisplayName("범위 변경 제안은 원본과 대상 양쪽을 볼 수 없으면 숨기고 수정도 거부한다")
	void scopeChangeCannotBeRevisedThroughMcp() throws Exception {
		MemoryView source = active("PROJECT", projectB.toString());
		var edit = maintenance("EDIT", source, new MemoryDraft("변경", "본문", "PROJECT", projectA.toString()));
		failure(reviewer, "memory_proposal_get", Map.of("projectId", projectA, "id", edit.id()));
		failure(reviewer, "memory_proposal_revise", Map.of("projectId", projectA, "id", edit.id(),
			"version", edit.version(), "title", "t", "content", "c"));
		failure(reviewer, "memory_proposal_get", Map.of("projectId", projectB, "id", edit.id()));
	}

	@Test
	@DisplayName("범위 변경 제안은 원본과 새 범위를 모두 볼 수 있으면 대상 규칙·기준 버전·이력과 함께 보인다")
	void scopeChangeVisibleWithBothScopes() throws Exception {
		MemoryView source = active("GLOBAL", null);
		var edit = maintenance("EDIT", source, new MemoryDraft("변경", "본문", "PROJECT", projectA.toString()));

		success(reviewer, "memory_proposal_list", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".proposals[?(@.id=='" + edit.id() + "')].baseVersion").value(source.version()));
		success(reviewer, "memory_proposal_get", Map.of("projectId", projectA, "id", edit.id()))
			.andExpect(jsonPath(CONTENT + ".memoryId").value(source.id().toString()))
			.andExpect(jsonPath(CONTENT + ".baseVersion").value(source.version()))
			.andExpect(jsonPath(CONTENT + ".history[0].event").value("PROPOSED"));
	}

	private final List<UUID> maintenanceHidden = new java.util.ArrayList<>();

	private MemoryView active(String scope, String scopeKey) {
		String title = "활성-" + UUID.randomUUID();
		var p = proposals.propose(new MemoryDraft(title, "본문", scope, scopeKey), List.of(), false);
		proposals.decide(p.id(), p.version(), "APPROVE");
		return memory.list().stream().filter(m -> m.title().equals(title)).findFirst().orElseThrow();
	}

	private dev.junyoung.omnia.memory.ProposalView maintenance(String action, MemoryView source, MemoryDraft output) {
		return this.maintenance.create(new dev.junyoung.omnia.memory.MaintenanceRequest(action, "ADMIN", "정리",
			List.of(new dev.junyoung.omnia.memory.SourceRef(source.id(), source.version())),
			output == null ? List.of() : List.of(output), List.of()));
	}

	private dev.junyoung.omnia.memory.ProposalView candidate(String scope, String scopeKey, List<UUID> evidence) {
		return proposals.propose(new MemoryDraft("제안", "본문", scope, scopeKey), evidence, false);
	}

	private Agent agent(Set<Permission> permissions) {
		UUID id = administration.createAgent("proposal-" + UUID.randomUUID(), null, permissions);
		return new Agent(id, administration.issueToken(id, null).token());
	}

	private ResultActions success(Agent agent, String tool, Map<String, ?> args) throws Exception {
		return call(agent, tool, args).andExpect(jsonPath("$.result.isError").value(false));
	}

	private ResultActions failure(Agent agent, String tool, Map<String, ?> args) throws Exception {
		return call(agent, tool, args).andExpect(jsonPath("$.result.isError").value(true));
	}

	private ResultActions call(Agent agent, String tool, Map<String, ?> args) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token())
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content(JSON.writeValueAsBytes(Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/call",
				"params", Map.of("name", tool, "arguments", args)))))
			.andExpect(status().isOk());
	}

	private record Agent(UUID id, String token) {
	}
}
