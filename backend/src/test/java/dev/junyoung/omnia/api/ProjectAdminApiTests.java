package dev.junyoung.omnia.api;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectWriter;
import dev.junyoung.omnia.project.document.CreateProjectDocumentCommand;
import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentWriter;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 프로젝트와 프로젝트 문서")
class ProjectAdminApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	@Autowired
	AgentAdministration agents;

	@Autowired
	ProjectWriter projects;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ProjectDocumentWriter documents;

	@Test
	@DisplayName("프로젝트를 만들고 상세를 조회한다")
	void createsProject() throws Exception {
		String id = created(send(post("/api/admin/projects"), """
			{"name":"Omnia","description":"설명","goal":"목표","repositoryUrl":"https://example.com/omnia"}"""));

		read("/api/admin/projects/" + id).andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(id))
			.andExpect(jsonPath("$.name").value("Omnia"))
			.andExpect(jsonPath("$.description").value("설명"))
			.andExpect(jsonPath("$.goal").value("목표"))
			.andExpect(jsonPath("$.repositoryUrl").value("https://example.com/omnia"))
			.andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.createdAt").exists());
	}

	@Test
	@DisplayName("보낸 필드만 수정하고 상태도 바꾼다")
	void updatesProject() throws Exception {
		UUID id = projects.create(new CreateProjectCommand("before", "설명", "목표", "https://example.com")).id();

		send(put("/api/admin/projects/" + id), "{\"name\":\"after\",\"status\":\"COMPLETED\"}")
			.andExpect(status().isNoContent());
		read("/api/admin/projects/" + id)
			.andExpect(jsonPath("$.name").value("after"))
			.andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.description").value("설명"))
			.andExpect(jsonPath("$.repositoryUrl").value("https://example.com"));

		send(put("/api/admin/projects/" + id), "{\"clearRepositoryUrl\":true}").andExpect(status().isNoContent());
		read("/api/admin/projects/" + id).andExpect(jsonPath("$.repositoryUrl").isEmpty());
	}

	@Test
	@DisplayName("프로젝트 목록을 상태로 거른다")
	void filtersProjectsByStatus() throws Exception {
		String active = project().toString();
		String archived = project().toString();
		send(put("/api/admin/projects/" + archived), "{\"status\":\"ARCHIVED\"}").andExpect(status().isNoContent());

		read("/api/admin/projects").andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.id=='" + active + "')]").exists())
			.andExpect(jsonPath("$[?(@.id=='" + archived + "')]").exists());
		read("/api/admin/projects?status=ARCHIVED").andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.id=='" + active + "')]").doesNotExist())
			.andExpect(jsonPath("$[?(@.id=='" + archived + "')]").exists());
	}

	@Test
	@DisplayName("프로젝트 응답에 상태별 작업 수가 들어 있고 작업이 없으면 0이다")
	void includesTaskCounts() throws Exception {
		UUID withTasks = project();
		UUID empty = project();
		jdbc.sql("INSERT INTO project.task (project_id, title, status) VALUES (?, 't', 'BLOCKED'), (?, 't', 'DONE'), (?, 't', 'DONE')")
			.params(withTasks, withTasks, withTasks).update();

		read("/api/admin/projects").andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.id=='" + withTasks + "')].taskCounts.blocked").value(1))
			.andExpect(jsonPath("$[?(@.id=='" + withTasks + "')].taskCounts.done").value(2))
			.andExpect(jsonPath("$[?(@.id=='" + withTasks + "')].taskCounts.todo").value(0))
			.andExpect(jsonPath("$[?(@.id=='" + empty + "')].taskCounts.inProgress").value(0))
			.andExpect(jsonPath("$[?(@.id=='" + empty + "')].taskCounts.cancelled").value(0));
	}

	@Test
	@DisplayName("프로젝트 입력이 잘못되면 400")
	void rejectsInvalidProject() throws Exception {
		send(post("/api/admin/projects"), "{\"name\":\" \"}").andExpect(status().isBadRequest());
		send(post("/api/admin/projects"), "{\"name\":\"" + "a".repeat(101) + "\"}").andExpect(status().isBadRequest());

		String path = "/api/admin/projects/" + project();
		send(put(path), "{}").andExpect(status().isBadRequest());
		send(put(path), "{\"repositoryUrl\":\"https://example.com\",\"clearRepositoryUrl\":true}")
			.andExpect(status().isBadRequest());
		send(put(path), "{\"status\":\"NOPE\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(containsString("NOPE")));
		read("/api/admin/projects?status=NOPE").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(containsString("NOPE")));
	}

	@Test
	@DisplayName("문서 목록은 본문 없이 유형으로 거르고 상세는 본문을 준다")
	void readsDocuments() throws Exception {
		UUID projectId = project();
		UUID context = document(projectId, "개요", DocumentType.CONTEXT);
		document(projectId, "결정", DocumentType.DECISION);
		document(project(), "다른 프로젝트", DocumentType.CONTEXT);
		String list = "/api/admin/projects/" + projectId + "/documents";

		read(list).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
		read(list + "?type=CONTEXT").andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(context.toString()))
			.andExpect(jsonPath("$[0].type").value("CONTEXT"))
			.andExpect(jsonPath("$[0].body").doesNotExist());
		read("/api/admin/project-documents/" + context).andExpect(status().isOk())
			.andExpect(jsonPath("$.projectId").value(projectId.toString()))
			.andExpect(jsonPath("$.title").value("개요"))
			.andExpect(jsonPath("$.body").value("본문"))
			.andExpect(jsonPath("$.version").value(1));
	}

	@Test
	@DisplayName("알 수 없는 문서 유형이면 400")
	void rejectsUnknownDocumentType() throws Exception {
		read("/api/admin/projects/" + project() + "/documents?type=NOPE").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(containsString("NOPE")));
	}

	@Test
	@DisplayName("없는 프로젝트나 문서면 404")
	void returnsNotFound() throws Exception {
		UUID unknown = UUID.randomUUID();

		read("/api/admin/projects/" + unknown).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(containsString(unknown.toString())));
		send(put("/api/admin/projects/" + unknown), "{\"name\":\"a\"}").andExpect(status().isNotFound());
		read("/api/admin/projects/" + unknown + "/documents").andExpect(status().isNotFound());
		read("/api/admin/project-documents/" + unknown).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("인증이 없으면 401이고 에이전트 토큰이면 403")
	void requiresAdminAuthentication() throws Exception {
		mvc.perform(get("/api/admin/projects")).andExpect(status().isUnauthorized());

		UUID agentId = agents.createAgent("api-project-auth", null, Set.of());
		String token = agents.issueToken(agentId, null).token();
		mvc.perform(get("/api/admin/projects").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isForbidden());
	}

	private UUID project() {
		return projects.create(new CreateProjectCommand("project", null, null, null)).id();
	}

	private UUID document(UUID projectId, String title, DocumentType type) {
		return documents.create(new CreateProjectDocumentCommand(projectId, title, "본문", type, null)).id();
	}

	private String created(ResultActions result) throws Exception {
		return JsonPath.read(result.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id");
	}

	private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, adminAuth())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions read(String path) throws Exception {
		return mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, adminAuth()));
	}

	private String adminAuth() {
		return "Bearer " + adminTokens.issue().token();
	}
}
