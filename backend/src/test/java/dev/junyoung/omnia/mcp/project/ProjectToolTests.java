package dev.junyoung.omnia.mcp.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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
import dev.junyoung.omnia.project.context.ProjectContextReader;
import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectStatus;
import dev.junyoung.omnia.project.core.ProjectWriter;
import dev.junyoung.omnia.project.core.UpdateProjectCommand;
import dev.junyoung.omnia.project.document.CreateProjectDocumentCommand;
import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentWriter;
import dev.junyoung.omnia.project.task.CreateTaskCommand;
import dev.junyoung.omnia.project.task.TaskWriter;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("프로젝트 MCP 도구")
class ProjectToolTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String CONTENT = "$.result.structuredContent";

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Autowired
	ProjectWriter projects;

	@Autowired
	ProjectContextReader contexts;

	@Autowired
	ProjectDocumentWriter documents;

	@Autowired
	TaskWriter tasks;

	UUID projectId;
	Agent reader;
	Agent writer;

	@BeforeEach
	void setUp() {
		projectId = projects.create(new CreateProjectCommand("Omnia", "협업 도구", "인수인계", null)).id();
		reader = agent(Set.of(Permission.PROJECT_READ));
		writer = agent(Set.of(Permission.PROJECT_READ, Permission.PROJECT_TASK_WRITE));
	}

	@Test
	@DisplayName("프로젝트 목록은 기본으로 활성 상태를 조회하고 상태로 거른다")
	void listsProjectsByStatus() throws Exception {
		UUID archived = projects.create(new CreateProjectCommand("보관", null, null, null)).id();
		projects.update(new UpdateProjectCommand(archived, null, null, null, null, false, ProjectStatus.ARCHIVED, null));

		success(reader, "project_list", Map.of())
			.andExpect(jsonPath(CONTENT + ".projects.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".projects[0].id").value(projectId.toString()))
			.andExpect(jsonPath(CONTENT + ".projects[0].status").value("ACTIVE"));
		success(reader, "project_list", Map.of("status", "ARCHIVED"))
			.andExpect(jsonPath(CONTENT + ".projects.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".projects[0].id").value(archived.toString()));
	}

	@Test
	@DisplayName("프로젝트 상세와 작업 시작에 필요한 맥락을 조회한다")
	void readsProjectAndContext() throws Exception {
		UUID designId = document(DocumentType.DESIGN);
		UUID taskId = task();
		String noteId = id(success(writer, "project_task_note_add",
			Map.of("taskId", taskId, "type", "HANDOFF", "body", "설계 검토가 남았다")));

		success(reader, "project_get", Map.of("id", projectId))
			.andExpect(jsonPath(CONTENT + ".id").value(projectId.toString()))
			.andExpect(jsonPath(CONTENT + ".goal").value("인수인계"));
		String contextResponse = success(reader, "project_context", Map.of("projectId", projectId))
			.andExpect(jsonPath(CONTENT + ".project.id").value(projectId.toString()))
			.andExpect(jsonPath(CONTENT + ".documents[0].id").value(designId.toString()))
			.andExpect(jsonPath(CONTENT + ".documents[0].version").value(1))
			.andExpect(jsonPath(CONTENT + ".activeTasks[0].id").value(taskId.toString()))
			.andExpect(jsonPath(CONTENT + ".recentNotes[0].id").value(noteId))
			.andExpect(jsonPath(CONTENT + ".recentNotes[0].taskId").value(taskId.toString()))
			.andExpect(jsonPath(CONTENT + ".recentNotes[0].body").value("설계 검토가 남았다"))
			.andExpect(jsonPath(CONTENT + ".recentActivities").isNotEmpty())
			.andReturn().getResponse().getContentAsString();
		assertThat(JSON.readTree(contextResponse).path("result").path("structuredContent"))
			.isEqualTo(JSON.valueToTree(contexts.get(projectId)));
	}

	@Test
	@DisplayName("문서 목록은 유형으로 거르고 본문은 상세에서 조회한다")
	void readsDocumentListAndBody() throws Exception {
		UUID designId = document(DocumentType.DESIGN);
		document(DocumentType.DECISION);

		success(reader, "project_document_list", Map.of("projectId", projectId))
			.andExpect(jsonPath(CONTENT + ".documents.length()").value(2));
		success(reader, "project_document_list", Map.of("projectId", projectId, "type", "DESIGN"))
			.andExpect(jsonPath(CONTENT + ".documents.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".documents[0].id").value(designId.toString()))
			.andExpect(jsonPath(CONTENT + ".documents[0].projectId").value(projectId.toString()))
			.andExpect(jsonPath(CONTENT + ".documents[0].version").value(1))
			.andExpect(jsonPath(CONTENT + ".documents[0].body").doesNotExist());
		success(reader, "project_document_get", Map.of("id", designId))
			.andExpect(jsonPath(CONTENT + ".id").value(designId.toString()))
			.andExpect(jsonPath(CONTENT + ".version").value(1))
			.andExpect(jsonPath(CONTENT + ".body").value("문서 본문"));
	}

	@Test
	@DisplayName("작업 생성·수정·기록은 인증된 에이전트를 남기고 조회에서 버전을 돌려준다")
	void handsOffTaskWithVersionAndAuthor() throws Exception {
		UUID parentId = task();
		Agent collaborator = agent(Set.of(Permission.PROJECT_TASK_WRITE));
		String taskId = id(success(writer, "project_task_create",
			Map.of("projectId", projectId, "parentId", parentId, "title", "검토", "description", "설계 검토"))
			.andExpect(jsonPath(CONTENT + ".version").value(1)));

		success(collaborator, "project_task_update",
			Map.of("id", taskId, "expectedVersion", 1, "status", "IN_PROGRESS", "priority", "HIGH"))
			.andExpect(jsonPath(CONTENT + ".id").value(taskId))
			.andExpect(jsonPath(CONTENT + ".version").value(2))
			.andExpect(jsonPath(CONTENT + ".changed").value(true));
		String noteId = id(success(collaborator, "project_task_note_add",
			Map.of("taskId", taskId, "type", "PROGRESS", "body", "초안 검토")));

		success(reader, "project_task_list", Map.of("projectId", projectId, "status", "IN_PROGRESS"))
			.andExpect(jsonPath(CONTENT + ".tasks.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".tasks[0].id").value(taskId))
			.andExpect(jsonPath(CONTENT + ".tasks[0].version").value(2));
		success(reader, "project_task_get", Map.of("id", parentId))
			.andExpect(jsonPath(CONTENT + ".children[0].id").value(taskId))
			.andExpect(jsonPath(CONTENT + ".children[0].version").value(2));
		success(reader, "project_task_get", Map.of("id", taskId))
			.andExpect(jsonPath(CONTENT + ".task.id").value(taskId))
			.andExpect(jsonPath(CONTENT + ".task.version").value(2))
			.andExpect(jsonPath(CONTENT + ".task.title").value("검토"))
			.andExpect(jsonPath(CONTENT + ".task.description").value("설계 검토"))
			.andExpect(jsonPath(CONTENT + ".task.priority").value("HIGH"))
			.andExpect(jsonPath(CONTENT + ".task.createdByAgentId").value(writer.id().toString()))
			.andExpect(jsonPath(CONTENT + ".notes[0].id").value(noteId))
			.andExpect(jsonPath(CONTENT + ".notes[0].taskId").value(taskId))
			.andExpect(jsonPath(CONTENT + ".notes[0].agentId").value(collaborator.id().toString()));
		success(reader, "project_context", Map.of("projectId", projectId))
			.andExpect(jsonPath(CONTENT + ".recentActivities[?(@.action=='STATUS_CHANGED')].agentId")
				.value(contains(collaborator.id().toString())));

		success(writer, "project_task_update",
			Map.of("id", taskId, "expectedVersion", 2, "detachFromParent", true, "description", ""))
			.andExpect(jsonPath(CONTENT + ".version").value(3));
		success(reader, "project_task_get", Map.of("id", taskId))
			.andExpect(jsonPath(CONTENT + ".task.parentId").doesNotExist())
			.andExpect(jsonPath(CONTENT + ".task.description").value(""));
	}

	@Test
	@DisplayName("읽기와 쓰기 권한을 각 도구에서 검사한다")
	void checksPermissions() throws Exception {
		Agent noPermissions = agent(Set.of());
		UUID designId = document(DocumentType.DESIGN);
		UUID taskId = task();
		Map<String, Map<String, ?>> reads = Map.of(
			"project_list", Map.of(),
			"project_get", Map.of("id", projectId),
			"project_context", Map.of("projectId", projectId),
			"project_document_list", Map.of("projectId", projectId),
			"project_document_get", Map.of("id", designId),
			"project_task_list", Map.of("projectId", projectId),
			"project_task_get", Map.of("id", taskId));
		Map<String, Map<String, ?>> writes = Map.of(
			"project_task_create", Map.of("projectId", projectId, "title", "작업"),
			"project_task_update", Map.of("id", taskId, "expectedVersion", 1, "status", "IN_PROGRESS"),
			"project_task_note_add", Map.of("taskId", taskId, "type", "PROGRESS", "body", "진행"));

		for (var entry : reads.entrySet()) {
			error(noPermissions, entry.getKey(), entry.getValue(), "Access Denied");
		}
		for (var entry : writes.entrySet()) {
			error(noPermissions, entry.getKey(), entry.getValue(), "Access Denied");
			error(reader, entry.getKey(), entry.getValue(), "Access Denied");
		}
		success(reader, "project_task_list", Map.of("projectId", projectId))
			.andExpect(jsonPath(CONTENT + ".tasks.length()").value(1))
			.andExpect(jsonPath(CONTENT + ".tasks[0].version").value(1));
		success(reader, "project_task_get", Map.of("id", taskId))
			.andExpect(jsonPath(CONTENT + ".notes").isEmpty());
	}

	@Test
	@DisplayName("없는 프로젝트, 문서, 작업은 확인할 도구를 안내한다")
	void rejectsUnknownTargets() throws Exception {
		UUID missing = UUID.randomUUID();
		for (String tool : List.of("project_context", "project_document_list", "project_task_list")) {
			error(reader, tool, Map.of("projectId", missing), "프로젝트를 찾을 수 없다");
		}
		call(reader, "project_get", Map.of("id", missing))
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value("프로젝트를 찾을 수 없다. project_list에서 프로젝트 id를 확인한다."));
		error(reader, "project_document_get", Map.of("id", missing), "문서를 찾을 수 없다");
		error(reader, "project_task_get", Map.of("id", missing), "작업을 찾을 수 없다");
		error(writer, "project_task_create", Map.of("projectId", missing, "title", "작업"), "프로젝트를 찾을 수 없다");
		error(writer, "project_task_create",
			Map.of("projectId", projectId, "parentId", missing, "title", "작업"), "상위 작업 id를 확인");
		error(writer, "project_task_update",
			Map.of("id", missing, "expectedVersion", 1, "status", "IN_PROGRESS"), "작업을 찾을 수 없다");
		error(writer, "project_task_note_add",
			Map.of("taskId", missing, "type", "PROGRESS", "body", "진행"), "작업을 찾을 수 없다");
	}

	@Test
	@DisplayName("버전 충돌은 재조회 후 변경을 확인하도록 안내한다")
	void rejectsStaleVersion() throws Exception {
		UUID taskId = task();
		success(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 1, "status", "IN_PROGRESS"));
		error(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 1, "status", "DONE"),
			"project_task_get으로 다시 조회해 변경 내용을 확인한 뒤 재시도");
		success(reader, "project_task_get", Map.of("id", taskId))
			.andExpect(jsonPath(CONTENT + ".task.status").value("IN_PROGRESS"))
			.andExpect(jsonPath(CONTENT + ".task.version").value(2));
	}

	@Test
	@DisplayName("잘못된 상태 전이와 작업 계층을 거부한다")
	void rejectsInvalidTransitionsAndParents() throws Exception {
		UUID taskId = task();
		String child = id(success(writer, "project_task_create",
			Map.of("projectId", projectId, "parentId", taskId, "title", "하위 작업")));
		UUID otherProject = projects.create(new CreateProjectCommand("다른 프로젝트", null, null, null)).id();
		UUID otherTask = tasks.create(new CreateTaskCommand(otherProject, null, "다른 작업", null, null, null)).id();

		error(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 1, "parentId", child), "순환");
		error(writer, "project_task_update",
			Map.of("id", taskId, "expectedVersion", 1, "parentId", otherTask), "같은 프로젝트");
		success(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 1, "status", "DONE"));
		error(writer, "project_task_update",
			Map.of("id", taskId, "expectedVersion", 2, "status", "IN_PROGRESS"), "DONE은 TODO로만");
		success(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 2, "status", "TODO"));
		success(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 3, "status", "CANCELLED"));
		error(writer, "project_task_update",
			Map.of("id", taskId, "expectedVersion", 4, "status", "TODO"), "CANCELLED는 종료 상태");
	}

	@Test
	@DisplayName("잘못된 값은 필드와 허용 값을 안내한다")
	void rejectsInvalidValues() throws Exception {
		UUID taskId = task();
		error(reader, "project_list", Map.of("status", "INVALID"), "status에 허용된 값은 [ACTIVE, COMPLETED, ARCHIVED]");
		error(reader, "project_document_list", Map.of("projectId", projectId, "type", "INVALID"),
			"type에 허용된 값은 [CONTEXT, DESIGN, DECISION, NOTE]");
		error(reader, "project_task_list", Map.of("projectId", projectId, "status", "INVALID"), "status에 허용된 값");
		error(writer, "project_task_create", Map.of("projectId", projectId, "title", "작업", "priority", "INVALID"),
			"priority에 허용된 값은 [LOW, MEDIUM, HIGH, URGENT]");
		error(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 1, "status", "INVALID"),
			"status에 허용된 값");
		error(writer, "project_task_note_add", Map.of("taskId", taskId, "type", "INVALID", "body", "진행"),
			"type에 허용된 값은 [COMMENT, PROGRESS, BLOCKER, HANDOFF, RESULT]");
		error(reader, "project_get", Map.of("id", "잘못된-id"), "올바른 UUID");
		error(writer, "project_task_create", Map.of("projectId", projectId, "title", " "), "title에 공백이 아닌 제목");
		error(writer, "project_task_update", Map.of("id", taskId, "status", "TODO"), "expectedVersion");
		error(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 1.5, "status", "TODO"),
			"expectedVersion");
		error(writer, "project_task_update", Map.of("id", taskId, "expectedVersion", 0, "status", "TODO"),
			"expectedVersion은 1 이상의 정수");
		error(writer, "project_task_note_add", Map.of("taskId", taskId, "type", "PROGRESS", "body", " "),
			"body에 공백이 아닌 기록");
	}

	@Test
	@DisplayName("도구 목록에는 프로젝트 도구 열 개와 필수 버전이 표시된다")
	void listsTenToolsWithRequiredVersion() throws Exception {
		String body = request(writer, Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/list"))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> all = JsonPath.read(body, "$.result.tools");
		List<Map<String, Object>> projectTools = all.stream()
			.filter(tool -> ((String) tool.get("name")).startsWith("project_")).toList();

		assertThat(projectTools).extracting(tool -> tool.get("name")).containsExactlyInAnyOrder(
			"project_list", "project_get", "project_context", "project_document_list", "project_document_get",
			"project_task_list", "project_task_get", "project_task_create", "project_task_update", "project_task_note_add");
		for (String tool : List.of("project_task_create", "project_task_update", "project_task_note_add")) {
			List<Map<String, Object>> properties =
				JsonPath.read(body, "$.result.tools[?(@.name=='" + tool + "')].inputSchema.properties");
			assertThat(properties).singleElement()
				.satisfies(fields -> assertThat(fields).doesNotContainKeys("agentId", "createdByAgentId"));
		}
		List<List<String>> required =
			JsonPath.read(body, "$.result.tools[?(@.name=='project_task_update')].inputSchema.required");
		assertThat(required).containsExactly(List.of("id", "expectedVersion"));
	}

	private UUID task() {
		return tasks.create(new CreateTaskCommand(projectId, null, "기존 작업", null, null, null)).id();
	}

	private UUID document(DocumentType type) {
		return documents.create(new CreateProjectDocumentCommand(projectId, "문서", "문서 본문", type, null)).id();
	}

	private Agent agent(Set<Permission> permissions) {
		UUID id = administration.createAgent("project-" + UUID.randomUUID(), null, permissions);
		return new Agent(id, administration.issueToken(id, null).token());
	}

	private String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), CONTENT + ".id");
	}

	private ResultActions success(Agent agent, String tool, Map<String, ?> args) throws Exception {
		return call(agent, tool, args).andExpect(jsonPath("$.result.isError").value(false));
	}

	private void error(Agent agent, String tool, Map<String, ?> args, String message) throws Exception {
		call(agent, tool, args)
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString(message)));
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
