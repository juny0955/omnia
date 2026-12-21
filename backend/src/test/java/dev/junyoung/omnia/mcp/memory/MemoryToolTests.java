package dev.junyoung.omnia.mcp.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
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

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectWriter;
import dev.junyoung.omnia.project.task.CreateTaskCommand;
import dev.junyoung.omnia.project.task.TaskWriter;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("메모리 MCP 도구")
class MemoryToolTests {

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

	@Autowired
	TaskWriter tasks;

	UUID projectA;
	UUID projectB;
	Agent full;

	@BeforeEach
	void setUp() {
		projectA = projects.create(new CreateProjectCommand("A", null, null, null)).id();
		projectB = projects.create(new CreateProjectCommand("B", null, null, null)).id();
		full = agent(Set.of(Permission.MEMORY_READ, Permission.MEMORY_OBSERVE, Permission.PROJECT_READ));
	}

	@Test
	@DisplayName("교정을 제출하고 승인하면 해당 프로젝트에서만 조회된다")
	void approvedRuleIsVisibleOnlyInItsProject() throws Exception {
		String experience = id(success(full, "memory_observe", Map.of("type", "correction", "context", "배포",
			"observation", "스테이징 누락", "feedback", "먼저 확인", "projectId", projectA)));
		var candidate = proposals.propose(
			new MemoryDraft("스테이징", "배포 전 스테이징 확인", "PROJECT", projectA.toString()),
			List.of(UUID.fromString(experience)), false);

		search(full, projectA).andExpect(jsonPath(CONTENT + ".memories.length()").value(0));
		proposals.decide(candidate.id(), candidate.version(), "APPROVE");
		MemoryView active = memory.list().stream().filter(m -> m.title().equals("스테이징")).findFirst().orElseThrow();

		search(full, projectA)
			.andExpect(jsonPath(CONTENT + ".memories.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".memories[0].id").value(active.id().toString()));
		search(full, projectB).andExpect(jsonPath(CONTENT + ".memories.length()").value(0));
		search(full, null).andExpect(jsonPath(CONTENT + ".memories.length()").value(0));

		MemoryView suspended = memory.change(active.id(), active.version(), "SUSPEND", null);
		search(full, projectA).andExpect(jsonPath(CONTENT + ".memories.length()").value(0));
		MemoryView resumed = memory.change(suspended.id(), suspended.version(), "RESUME", null);
		memory.change(resumed.id(), resumed.version(), "ARCHIVE", null);
		search(full, projectA).andExpect(jsonPath(CONTENT + ".memories.length()").value(0));
	}

	@Test
	@DisplayName("범위 변경 제안은 승인 전에는 이전 프로젝트에만 승인 후에는 새 프로젝트에만 노출된다")
	void scopeChangeVisibility() throws Exception {
		activeRule("PROJECT", projectA.toString());
		MemoryView source = memory.list().stream().filter(m -> m.title().equals("규칙-PROJECT")).findFirst().orElseThrow();
		var proposal = maintenance.create(new dev.junyoung.omnia.memory.MaintenanceRequest("EDIT", "ADMIN", "범위 변경",
			List.of(new dev.junyoung.omnia.memory.SourceRef(source.id(), source.version())),
			List.of(new MemoryDraft(source.title(), source.content(), "PROJECT", projectB.toString())), List.of()));
		search(full, projectA).andExpect(jsonPath(CONTENT + ".memories.length()").value(1));
		search(full, projectB).andExpect(jsonPath(CONTENT + ".memories.length()").value(0));
		proposals.decide(proposal.id(), proposal.version(), "APPROVE");
		search(full, projectA).andExpect(jsonPath(CONTENT + ".memories.length()").value(0));
		search(full, projectB).andExpect(jsonPath(CONTENT + ".memories[0].id").value(source.id().toString()));
	}

	@Test
	@DisplayName("project_context는 memory:read가 있을 때만 활성 규칙을 합친다")
	void projectContextMergesOnlyForReaders() throws Exception {
		activeRule("PROJECT", projectA.toString());
		Agent withoutMemory = agent(Set.of(Permission.PROJECT_READ));

		success(full, "project_context", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".memories.length()").value(1));
		success(full, "project_context", Map.of("projectId", projectB))
			.andExpect(jsonPath(CONTENT + ".memories.length()").value(0));
		success(withoutMemory, "project_context", Map.of("projectId", projectA))
			.andExpect(jsonPath(CONTENT + ".memories").doesNotExist());
	}

	@Test
	@DisplayName("project_context와 memory_search는 같은 규칙을 범위 순으로 id·version·scope와 함께 준다")
	void contextAndSearchAgreeOnOrderedRules() throws Exception {
		activeRule("GLOBAL", null);
		activeRule("PROJECT", projectA.toString());

		for (ResultActions r : List.of(search(full, projectA), success(full, "project_context", Map.of("projectId", projectA)))) {
			r.andExpect(jsonPath(CONTENT + ".memories.length()").value(2))
				.andExpect(jsonPath(CONTENT + ".memories[0].scope").value("PROJECT"))
				.andExpect(jsonPath(CONTENT + ".memories[1].scope").value("GLOBAL"))
				.andExpect(jsonPath(CONTENT + ".memories[0].id").exists())
				.andExpect(jsonPath(CONTENT + ".memories[0].version").value(1));
		}
	}

	@Test
	@DisplayName("프로젝트 규칙이 20건을 넘어도 memory_search와 project_context가 전역 규칙까지 모두 준다")
	void returnsMoreThanTwentyRules() throws Exception {
		activeRule("GLOBAL", null);
		for (int i = 0; i < 21; i++) activeRule("PROJECT", projectA.toString());

		for (ResultActions r : List.of(search(full, projectA), success(full, "project_context", Map.of("projectId", projectA)))) {
			r.andExpect(jsonPath(CONTENT + ".memories.length()").value(22))
				.andExpect(jsonPath(CONTENT + ".memories[20].scope").value("PROJECT"))
				.andExpect(jsonPath(CONTENT + ".memories[21].scope").value("GLOBAL"));
		}
	}

	@Test
	@DisplayName("전역 규칙은 projectId 없이 조회되고 기계 범위는 서버가 아는 값으로만 맞춘다")
	void scopesGlobalAndMachine() throws Exception {
		activeRule("GLOBAL", null);
		UUID machine = machines.create("m-" + UUID.randomUUID(), null);
		activeRule("MACHINE", machine.toString());
		Agent onMachine = agent(Set.of(Permission.MEMORY_READ));
		administration.setMachine(onMachine.id(), machine);

		search(onMachine, null).andExpect(jsonPath(CONTENT + ".memories.length()").value(2));
		search(agent(Set.of(Permission.MEMORY_READ)), null).andExpect(jsonPath(CONTENT + ".memories.length()").value(1));
		call(onMachine, "memory_search", Map.of("machineId", machine))
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath(CONTENT + ".memories.length()").value(2));
	}

	@Test
	@DisplayName("권한이 없거나 프로젝트를 읽을 수 없으면 도구 오류이다")
	void deniesWithoutPermissions() throws Exception {
		Agent noObserve = agent(Set.of(Permission.MEMORY_READ, Permission.PROJECT_READ));
		Agent noRead = agent(Set.of(Permission.MEMORY_OBSERVE));
		Agent noProject = agent(Set.of(Permission.MEMORY_READ, Permission.MEMORY_OBSERVE));

		failure(noObserve, "memory_observe", observation(projectA, null));
		failure(noRead, "memory_search", Map.of());
		failure(noProject, "memory_search", Map.of("projectId", projectA));
		failure(noProject, "memory_observe", observation(projectA, null));
		success(noProject, "memory_observe", observation(null, null));
	}

	@Test
	@DisplayName("없는 프로젝트와 다른 프로젝트의 작업은 거부한다")
	void validatesProjectAndTaskRelation() throws Exception {
		UUID taskOfB = tasks.create(new CreateTaskCommand(projectB, null, "작업", null, null, null)).id();

		failure(full, "memory_observe", observation(UUID.randomUUID(), null))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("프로젝트를 찾을 수 없다")));
		failure(full, "memory_observe", observation(projectA, taskOfB))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("작업")));
		failure(full, "memory_search", Map.of("projectId", projectA, "taskId", taskOfB));
		failure(full, "memory_search", Map.of("taskId", taskOfB));
		failure(full, "memory_observe", observation(null, taskOfB));
		success(full, "memory_observe", observation(projectB, taskOfB));
	}

	@Test
	@DisplayName("도구 입력에는 호출자가 정하는 에이전트·기계·도구 필드가 없다")
	void toolsDoNotAcceptIdentityFields() throws Exception {
		String body = request(full, Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/list"))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> tools = JsonPath.read(body, "$.result.tools[?(@.name=='memory_observe' || @.name=='memory_search')]");

		assertThat(tools).extracting(tool -> tool.get("name")).containsExactlyInAnyOrder("memory_observe", "memory_search");
		for (Map<String, Object> tool : tools) {
			@SuppressWarnings("unchecked")
			Map<String, Object> properties = (Map<String, Object>) ((Map<String, Object>) tool.get("inputSchema")).get("properties");
			assertThat(properties).doesNotContainKeys("agentId", "machineId", "tool", "scope", "scopeKey");
		}
	}

	private void activeRule(String scope, String scopeKey) {
		var candidate = proposals.propose(new MemoryDraft("규칙-" + scope, "본문", scope, scopeKey), List.of(), false);
		proposals.decide(candidate.id(), candidate.version(), "APPROVE");
	}

	private Map<String, Object> observation(UUID project, UUID task) {
		var args = new java.util.HashMap<String, Object>(Map.of("type", "SUCCESS", "context", "상황", "observation", "관찰"));
		if (project != null) args.put("projectId", project);
		if (task != null) args.put("taskId", task);
		return args;
	}

	private ResultActions search(Agent agent, UUID project) throws Exception {
		return success(agent, "memory_search", project == null ? Map.of() : Map.of("projectId", project));
	}

	private Agent agent(Set<Permission> permissions) {
		UUID id = administration.createAgent("memory-" + UUID.randomUUID(), null, permissions);
		return new Agent(id, administration.issueToken(id, null).token());
	}

	private String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), CONTENT + ".id");
	}

	private ResultActions success(Agent agent, String tool, Map<String, ?> args) throws Exception {
		return call(agent, tool, args).andExpect(jsonPath("$.result.isError").value(false));
	}

	private ResultActions failure(Agent agent, String tool, Map<String, ?> args) throws Exception {
		return call(agent, tool, args).andExpect(jsonPath("$.result.isError").value(true));
	}

	private ResultActions call(Agent agent, String tool, Map<String, ?> args) throws Exception {
		return request(agent, Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/call",
			"params", Map.of("name", tool, "arguments", args))).andExpect(status().isOk());
	}

	private ResultActions request(Agent agent, Map<String, ?> request) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token())
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content(JSON.writeValueAsBytes(request)));
	}

	private record Agent(UUID id, String token) {
	}
}
