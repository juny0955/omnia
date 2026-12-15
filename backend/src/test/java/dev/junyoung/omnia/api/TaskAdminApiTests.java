package dev.junyoung.omnia.api;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectWriter;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 작업과 작업 기록")
class TaskAdminApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	@Autowired
	ProjectWriter projects;

	@Test
	@DisplayName("작업을 만들면 사용자 작업으로 저장되고 상세를 조회한다")
	void createsTask() throws Exception {
		String projectId = project();
		String id = created(send(post("/api/admin/projects/" + projectId + "/tasks"),
			"{\"title\":\"설계\",\"description\":\"설명\",\"priority\":\"HIGH\"}"));

		read("/api/admin/tasks/" + id).andExpect(status().isOk())
			.andExpect(jsonPath("$.projectId").value(projectId))
			.andExpect(jsonPath("$.parentId").isEmpty())
			.andExpect(jsonPath("$.title").value("설계"))
			.andExpect(jsonPath("$.description").value("설명"))
			.andExpect(jsonPath("$.status").value("TODO"))
			.andExpect(jsonPath("$.priority").value("HIGH"))
			.andExpect(jsonPath("$.createdByAgentId").isEmpty())
			.andExpect(jsonPath("$.version").value(1));
	}

	@Test
	@DisplayName("프로젝트의 작업 목록을 상태로 거른다")
	void filtersTasksByStatus() throws Exception {
		String projectId = project();
		String todo = task(projectId, null);
		String started = task(projectId, null);
		task(project(), null);
		update(started, "{\"expectedVersion\":1,\"status\":\"IN_PROGRESS\"}").andExpect(status().isOk());
		String list = "/api/admin/projects/" + projectId + "/tasks";

		read(list).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
		read(list + "?status=IN_PROGRESS").andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(started));
		read(list + "?status=TODO")
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(todo));
	}

	@Test
	@DisplayName("하위 작업을 조회하고 최상위로 옮긴다")
	void listsAndDetachesChildren() throws Exception {
		String projectId = project();
		String parent = task(projectId, null);
		String child = task(projectId, parent);
		String children = "/api/admin/tasks/" + parent + "/children";

		read(children).andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(child))
			.andExpect(jsonPath("$[0].parentId").value(parent));

		update(child, "{\"expectedVersion\":1,\"detachFromParent\":true}").andExpect(status().isOk());
		read(children).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	@DisplayName("수정하면 새 version을 돌려주고 바뀐 값이 없으면 version이 그대로다")
	void updatesTask() throws Exception {
		String id = task(project(), null);

		update(id, "{\"expectedVersion\":1,\"title\":\"after\",\"priority\":\"URGENT\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(2))
			.andExpect(jsonPath("$.changed").value(true));
		update(id, "{\"expectedVersion\":2,\"title\":\"after\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(2))
			.andExpect(jsonPath("$.changed").value(false));
		read("/api/admin/tasks/" + id)
			.andExpect(jsonPath("$.title").value("after"))
			.andExpect(jsonPath("$.priority").value("URGENT"));
	}

	@Test
	@DisplayName("expectedVersion이 현재와 다르면 409이고 수정하지 않는다")
	void rejectsStaleVersion() throws Exception {
		String id = task(project(), null);
		update(id, "{\"expectedVersion\":1,\"title\":\"first\"}").andExpect(status().isOk());

		update(id, "{\"expectedVersion\":1,\"title\":\"second\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value(containsString(id)));
		read("/api/admin/tasks/" + id).andExpect(jsonPath("$.title").value("first"));
	}

	@Test
	@DisplayName("허용되지 않는 상태 전이, 순환, 다른 프로젝트의 상위 작업은 400")
	void rejectsRuleViolations() throws Exception {
		String projectId = project();
		String parent = task(projectId, null);
		String child = task(projectId, parent);
		String other = task(project(), null);

		update(parent, "{\"expectedVersion\":1,\"parentId\":\"" + child + "\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(containsString("cycle")));
		update(child, "{\"expectedVersion\":1,\"parentId\":\"" + other + "\"}").andExpect(status().isBadRequest());
		send(post("/api/admin/projects/" + projectId + "/tasks"),
			"{\"title\":\"a\",\"parentId\":\"" + other + "\"}").andExpect(status().isBadRequest());

		update(child, "{\"expectedVersion\":1,\"status\":\"CANCELLED\"}").andExpect(status().isOk());
		update(child, "{\"expectedVersion\":2,\"status\":\"TODO\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(containsString("CANCELLED")));
	}

	@Test
	@DisplayName("작업 입력이 잘못되면 400")
	void rejectsInvalidTask() throws Exception {
		String projectId = project();
		String tasks = "/api/admin/projects/" + projectId + "/tasks";
		String id = task(projectId, null);

		send(post(tasks), "{\"title\":\" \"}").andExpect(status().isBadRequest());
		send(post(tasks), "{\"title\":\"a\",\"priority\":\"NOPE\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(containsString("NOPE")));
		read(tasks + "?status=NOPE").andExpect(status().isBadRequest());
		update(id, "{\"title\":\"a\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(containsString("expectedVersion")));
		update(id, "{\"expectedVersion\":1}").andExpect(status().isBadRequest());
		update(id, "{\"expectedVersion\":1,\"status\":\"NOPE\"}").andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("작업 기록을 추가하면 사용자 기록으로 목록에 나온다")
	void addsNote() throws Exception {
		String notes = "/api/admin/tasks/" + task(project(), null) + "/notes";

		String id = created(send(post(notes), "{\"type\":\"PROGRESS\",\"body\":\"절반 완료\"}"));

		read(notes).andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(id))
			.andExpect(jsonPath("$[0].type").value("PROGRESS"))
			.andExpect(jsonPath("$[0].body").value("절반 완료"))
			.andExpect(jsonPath("$[0].agentId").isEmpty());
	}

	@Test
	@DisplayName("기록의 유형이나 본문이 잘못되면 400")
	void rejectsInvalidNote() throws Exception {
		String notes = "/api/admin/tasks/" + task(project(), null) + "/notes";

		send(post(notes), "{\"type\":\"NOPE\",\"body\":\"a\"}").andExpect(status().isBadRequest());
		send(post(notes), "{\"body\":\"a\"}").andExpect(status().isBadRequest());
		send(post(notes), "{\"type\":\"COMMENT\",\"body\":\" \"}").andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("없는 프로젝트나 작업이면 404")
	void returnsNotFound() throws Exception {
		String unknown = UUID.randomUUID().toString();
		String task = "/api/admin/tasks/" + unknown;

		read("/api/admin/projects/" + unknown + "/tasks").andExpect(status().isNotFound());
		send(post("/api/admin/projects/" + unknown + "/tasks"), "{\"title\":\"a\"}").andExpect(status().isNotFound());
		send(post("/api/admin/projects/" + project() + "/tasks"),
			"{\"title\":\"a\",\"parentId\":\"" + unknown + "\"}").andExpect(status().isNotFound());
		read(task).andExpect(status().isNotFound());
		read(task + "/children").andExpect(status().isNotFound());
		update(unknown, "{\"expectedVersion\":1,\"title\":\"a\"}").andExpect(status().isNotFound());
		read(task + "/notes").andExpect(status().isNotFound());
		send(post(task + "/notes"), "{\"type\":\"COMMENT\",\"body\":\"a\"}").andExpect(status().isNotFound());
	}

	private String project() {
		return projects.create(new CreateProjectCommand("project", null, null, null)).id().toString();
	}

	private String task(String projectId, String parentId) throws Exception {
		String parent = parentId == null ? "null" : "\"" + parentId + "\"";
		return created(send(post("/api/admin/projects/" + projectId + "/tasks"),
			"{\"title\":\"task\",\"parentId\":" + parent + "}"));
	}

	private ResultActions update(String taskId, String body) throws Exception {
		return send(put("/api/admin/tasks/" + taskId), body);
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
