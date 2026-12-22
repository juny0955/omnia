package dev.junyoung.omnia.memory;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor;
import dev.junyoung.omnia.curation.internal.executor.LearningExecutor;
import dev.junyoung.omnia.curation.internal.maintenance.ChatMaintenanceLlm;
import dev.junyoung.omnia.memory.learning.LearningModel;
import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectWriter;
import tools.jackson.databind.json.JsonMapper;

/** 메모리 회귀 테스트 공통 기반. MCP·관리자 API는 실제 경로로 부르고 모델만 가짜로 바꾼다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
abstract class MemoryRegressionSupport {
	static final JsonMapper JSON = JsonMapper.builder().build();
	static final String CONTENT = "$.result.structuredContent";
	static final String MEMORY_RUNS = "/api/admin/curation/memory/runs";

	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;
	@Autowired JdbcClient jdbc;
	@Autowired AgentAdministration administration;
	@Autowired ProjectWriter projects;
	@Autowired MemoryService memory;
	@Autowired ProposalService proposals;
	@Autowired MaintenanceService maintenance;
	@MockitoBean LearningExecutor learningExecutor;
	@MockitoBean ChatMaintenanceLlm maintenanceLlm;
	@MockitoBean CurationExecutor inboxExecutor;

	UUID projectId;
	Agent agent;

	record Agent(UUID id, String token) {
	}

	@BeforeEach
	@AfterEach
	void reset() {
		jdbc.sql("TRUNCATE memory.evidence, memory.revision, memory.proposal, memory.feedback, memory.memory, memory.experience CASCADE").update();
		jdbc.sql("DELETE FROM curation.memory_analysis").update();
		jdbc.sql("DELETE FROM curation.memory_run").update();
		jdbc.sql("DELETE FROM curation.run").update();
		jdbc.sql("UPDATE curation.memory_setting SET enabled = false, llm_model_id = null, cron = null, zone = 'UTC', timeout_seconds = 300").update();
		jdbc.sql("UPDATE curation.setting SET enabled = false, llm_model_id = null").update();
	}

	@BeforeEach
	void createActors() {
		projectId = projects.create(new CreateProjectCommand("회귀-" + UUID.randomUUID(), null, null, null)).id();
		agent = agent(Set.of(Permission.MEMORY_READ, Permission.MEMORY_OBSERVE, Permission.PROJECT_READ));
	}

	Agent agent(Set<Permission> permissions) {
		UUID id = administration.createAgent("regression-" + UUID.randomUUID(), null, permissions);
		return new Agent(id, administration.issueToken(id, null).token());
	}

	void useLearning(LearningModel model) {
		when(learningExecutor.open(any(), any())).thenReturn(model);
	}

	void enableMemoryCuration() {
		jdbc.sql("UPDATE curation.memory_setting SET enabled = true, llm_model_id = ?").param(UUID.randomUUID()).update();
	}

	String admin() {
		return "Bearer " + tokens.issue().token();
	}

	ResultActions adminGet(String path) throws Exception {
		return mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, admin())).andExpect(status().isOk());
	}

	ResultActions adminPost(String path, Object body) throws Exception {
		return mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, admin()).contentType(MediaType.APPLICATION_JSON)
			.content(JSON.writeValueAsBytes(body)));
	}

	String json(ResultActions r) throws Exception {
		return r.andReturn().getResponse().getContentAsString();
	}

	/** 메모리 큐레이션을 관리자 API로 시작하고 끝날 때까지 기다려 상세를 돌려준다. */
	String runMemoryCuration() throws Exception {
		UUID id = UUID.fromString(JsonPath.read(json(adminPost(MEMORY_RUNS, Map.of()).andExpect(status().isAccepted())), "$.id"));
		return awaitRun(id);
	}

	String awaitRun(UUID id) throws Exception {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while ("RUNNING".equals(jdbc.sql("SELECT status FROM curation.memory_run WHERE id = ?").param(id).query(String.class).single())
			&& System.nanoTime() < deadline) Thread.sleep(20);
		return json(adminGet(MEMORY_RUNS + "/" + id));
	}

	List<Map<String, Object>> pending() throws Exception {
		return JsonPath.read(json(adminGet("/api/admin/memory/proposals")), "$");
	}

	void decide(Map<String, Object> proposal, String action) throws Exception {
		adminPost("/api/admin/memory/proposals/" + proposal.get("id"), Map.of("version", proposal.get("version"), "action", action))
			.andExpect(status().isNoContent());
	}

	String experienceStatus(UUID id) throws Exception {
		List<String> s = JsonPath.read(json(adminGet("/api/admin/memory/experiences")), "$[?(@.id=='" + id + "')].status");
		return s.getFirst();
	}

	UUID observe(String type, String observation, UUID project) throws Exception {
		var args = new java.util.HashMap<String, Object>(Map.of("type", type, "context", "작업", "observation", observation));
		if (project != null) args.put("projectId", project);
		return UUID.fromString(JsonPath.read(json(success(agent, "memory_observe", args)), CONTENT + ".id"));
	}

	ResultActions search(UUID project) throws Exception {
		return success(agent, "memory_search", project == null ? Map.of() : Map.of("projectId", project));
	}

	ResultActions context() throws Exception {
		return success(agent, "project_context", Map.of("projectId", projectId));
	}

	/** memory_search와 project_context가 같은 활성 규칙 제목을 돌려주는지 확인하려고 제목을 모은다. */
	List<String> visibleTitles() throws Exception {
		List<String> fromSearch = JsonPath.read(json(search(projectId)), CONTENT + ".memories[*].title");
		List<String> fromContext = JsonPath.read(json(context()), CONTENT + ".memories[*].title");
		org.assertj.core.api.Assertions.assertThat(fromContext).isEqualTo(fromSearch);
		return fromSearch;
	}

	ResultActions success(Agent a, String tool, Map<String, ?> args) throws Exception {
		return call(a, tool, args).andExpect(jsonPath("$.result.isError").value(false));
	}

	ResultActions call(Agent a, String tool, Map<String, ?> args) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + a.token())
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content(JSON.writeValueAsBytes(Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/call",
				"params", Map.of("name", tool, "arguments", args)))))
			.andExpect(status().isOk());
	}
}
