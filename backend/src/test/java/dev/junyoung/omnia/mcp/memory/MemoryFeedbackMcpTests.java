package dev.junyoung.omnia.mcp.memory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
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
@DisplayName("메모리 피드백 MCP 도구")
class MemoryFeedbackMcpTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String CONTENT = "$.result.structuredContent";

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Autowired
	MemoryService memory;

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
	@DisplayName("활성 메모리의 피드백은 한 번만 기록되고 재전송은 duplicate로 돌아온다")
	void recordsOnceAndFlagsDuplicate() throws Exception {
		MemoryView active = activeRule("PROJECT", projectA.toString());
		UUID task = tasks.create(new CreateTaskCommand(projectA, null, "작업", null, null, null)).id();
		Map<String, Object> args = feedback(active, "HELPFUL", Map.of("projectId", projectA, "taskId", task));

		success(full, args)
			.andExpect(jsonPath(CONTENT + ".duplicate").value(false))
			.andExpect(jsonPath(CONTENT + ".lateVersion").value(false))
			.andExpect(jsonPath(CONTENT + ".outcome").value("HELPFUL"));
		success(full, feedback(active, "INCORRECT", Map.of("projectId", projectA, "taskId", task)))
			.andExpect(jsonPath(CONTENT + ".duplicate").value(true))
			.andExpect(jsonPath(CONTENT + ".outcome").value("HELPFUL"));
	}

	@Test
	@DisplayName("그 버전이 활성이었다면 이후 중지·재개로 버전이 올라가도 늦은 피드백으로 받는다")
	void acceptsLateFeedbackForServedVersion() throws Exception {
		MemoryView active = activeRule("GLOBAL", null);
		MemoryView suspended = memory.change(active.id(), active.version(), "SUSPEND", null);
		MemoryView resumed = memory.change(suspended.id(), suspended.version(), "RESUME", null);

		success(full, feedback(active, "OUTDATED", Map.of()))
			.andExpect(jsonPath(CONTENT + ".lateVersion").value(true));
		success(full, feedback(resumed, "HELPFUL", Map.of()))
			.andExpect(jsonPath(CONTENT + ".lateVersion").value(false));
	}

	@Test
	@DisplayName("제공된 적 없는 버전, 미래 버전, 범위를 벗어난 버전은 거부한다")
	void rejectsVersionsNeverServedOrOutOfRange() throws Exception {
		MemoryView candidate = memory.propose(new MemoryDraft("규칙", "본문", "GLOBAL", null), List.of());
		MemoryView active = memory.change(candidate.id(), candidate.version(), "APPROVE", null);
		MemoryView suspended = memory.change(active.id(), active.version(), "SUSPEND", null);

		failure(full, feedback(candidate.id(), candidate.version(), "HELPFUL", Map.of()));
		failure(full, feedback(suspended.id(), suspended.version(), "HELPFUL", Map.of()));
		failure(full, feedback(active.id(), suspended.version() + 1, "HELPFUL", Map.of()));
		failure(full, feedback(active.id(), 0, "HELPFUL", Map.of()));
		failure(full, feedback(active.id(), -1, "HELPFUL", Map.of()));
		success(full, feedback(active, "HELPFUL", Map.of()));
	}

	@Test
	@DisplayName("후보·거절 메모리와 없는 메모리는 피드백할 수 없다")
	void rejectsInactiveMemories() throws Exception {
		MemoryView candidate = memory.propose(new MemoryDraft("규칙", "본문", "GLOBAL", null), List.of());
		MemoryView toReject = memory.propose(new MemoryDraft("규칙2", "본문", "GLOBAL", null), List.of());
		MemoryView rejected = memory.change(toReject.id(), toReject.version(), "REJECT", null);

		failure(full, feedback(candidate, "HELPFUL", Map.of()));
		failure(full, feedback(rejected, "HELPFUL", Map.of()));
		failure(full, feedback(UUID.randomUUID(), 1, "HELPFUL", Map.of()));
	}

	@Test
	@DisplayName("권한이 없거나 적용 범위가 아니면 거부한다")
	void deniesUnauthorizedOrOutOfScope() throws Exception {
		MemoryView ruleA = activeRule("PROJECT", projectA.toString());
		MemoryView global = activeRule("GLOBAL", null);
		Agent noObserve = agent(Set.of(Permission.MEMORY_READ, Permission.PROJECT_READ));
		Agent noRead = agent(Set.of(Permission.MEMORY_OBSERVE, Permission.PROJECT_READ));
		Agent noProject = agent(Set.of(Permission.MEMORY_READ, Permission.MEMORY_OBSERVE));
		UUID taskOfB = tasks.create(new CreateTaskCommand(projectB, null, "작업", null, null, null)).id();

		failure(noObserve, feedback(global, "HELPFUL", Map.of()));
		failure(noRead, feedback(global, "HELPFUL", Map.of()));
		failure(noProject, feedback(ruleA, "HELPFUL", Map.of("projectId", projectA)));
		failure(noProject, feedback(ruleA, "HELPFUL", Map.of()));
		failure(full, feedback(ruleA, "HELPFUL", Map.of()));
		failure(full, feedback(ruleA, "HELPFUL", Map.of("projectId", projectB)));
		failure(full, feedback(ruleA, "HELPFUL", Map.of("projectId", UUID.randomUUID())));
		failure(full, feedback(global, "HELPFUL", Map.of("projectId", projectA, "taskId", taskOfB)));
		failure(full, feedback(global, "HELPFUL", Map.of("taskId", taskOfB)));
		success(noProject, feedback(global, "HELPFUL", Map.of()));
	}

	@Test
	@DisplayName("호출자가 보낸 도구·기계 값으로는 도구·기계 범위 메모리를 맞출 수 없다")
	void ignoresCallerIdentityFields() throws Exception {
		MemoryView tool = activeRule("TOOL", "claude-code");

		failure(full, feedback(tool, "HELPFUL", Map.of("tool", "claude-code", "machineId", UUID.randomUUID())));
	}

	private MemoryView activeRule(String scope, String scopeKey) {
		MemoryView candidate = memory.propose(new MemoryDraft("규칙", "본문", scope, scopeKey), List.of());
		return memory.change(candidate.id(), candidate.version(), "APPROVE", null);
	}

	private Map<String, Object> feedback(MemoryView view, String outcome, Map<String, Object> extra) {
		return feedback(view.id(), view.version(), outcome, extra);
	}

	private Map<String, Object> feedback(UUID memoryId, int version, String outcome, Map<String, Object> extra) {
		var args = new HashMap<String, Object>(extra);
		args.put("memoryId", memoryId);
		args.put("version", version);
		args.put("outcome", outcome);
		return args;
	}

	private Agent agent(Set<Permission> permissions) {
		UUID id = administration.createAgent("memory-" + UUID.randomUUID(), null, permissions);
		return new Agent(id, administration.issueToken(id, null).token());
	}

	private ResultActions success(Agent agent, Map<String, ?> args) throws Exception {
		return call(agent, args).andExpect(jsonPath("$.result.isError").value(false));
	}

	private ResultActions failure(Agent agent, Map<String, ?> args) throws Exception {
		return call(agent, args).andExpect(jsonPath("$.result.isError").value(true));
	}

	private ResultActions call(Agent agent, Map<String, ?> args) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token())
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content(JSON.writeValueAsBytes(Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/call",
				"params", Map.of("name", "memory_feedback", "arguments", args)))))
			.andExpect(status().isOk());
	}

	private record Agent(UUID id, String token) {
	}
}
