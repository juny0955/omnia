package dev.junyoung.omnia.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryService;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 메모리")
class MemoryAdminApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	@Autowired
	AgentAdministration agents;

	@Autowired
	MemoryService memory;

	@Test
	@DisplayName("경험을 근거로 제안하고 승인한 뒤 보관한다")
	void proposesApprovesAndArchives() throws Exception {
		UUID agentId = agents.createAgent("memory-" + UUID.randomUUID(), null, Set.of());
		UUID experience = memory.observe(new ExperienceView(null, "CORRECTION", "배포 작업", "스테이징을 건너뜀",
			"스테이징을 먼저 확인한다", null, null, agentId));

		read("/api/admin/memory/experiences").andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.id=='" + experience + "')]").isNotEmpty())
			.andExpect(jsonPath("$[?(@.id=='" + experience + "')].status").value("PENDING"));
		String created = send(post("/api/admin/memory"), """
			{"draft":{"title":"스테이징 확인","content":"배포 전에 스테이징을 확인한다","scope":"GLOBAL","scopeKey":null},
			"experienceIds":["%s"]}""".formatted(experience))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andReturn().getResponse().getContentAsString();
		String proposal = JsonPath.read(created, "$.id");
		int proposalVersion = JsonPath.read(created, "$.version");

		read("/api/admin/memory/experiences")
			.andExpect(jsonPath("$[?(@.id=='" + experience + "')].status").value("PENDING"));
		send(post("/api/admin/memory/proposals/" + proposal),
			"{\"version\":%d,\"action\":\"APPROVE\"}".formatted(proposalVersion)).andExpect(status().isNoContent());
		String list = read("/api/admin/memory").andExpect(jsonPath("$[?(@.title=='스테이징 확인')].status").value("ACTIVE"))
			.andReturn().getResponse().getContentAsString();
		String id = JsonPath.<java.util.List<String>>read(list, "$[?(@.title=='스테이징 확인')].id").get(0);
		int version = JsonPath.<java.util.List<Integer>>read(list, "$[?(@.title=='스테이징 확인')].version").get(0);
		read("/api/admin/memory/" + id + "/evidence").andExpect(status().isOk())
			.andExpect(jsonPath("$[0].id").value(experience.toString()));
		send(post("/api/admin/memory/" + id), "{\"version\":%d,\"action\":\"ARCHIVE\"}".formatted(version))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.memoryId").value(id)).andExpect(jsonPath("$.action").value("ARCHIVE"));
		read("/api/admin/memory").andExpect(jsonPath("$[?(@.id=='" + id + "')].status").value("ARCHIVED"));
	}

	@Test
	@DisplayName("잘못된 요청은 400, 오래된 version은 409")
	void rejectsInvalidAndStale() throws Exception {
		send(post("/api/admin/memory"), """
			{"draft":{"title":"","content":"","scope":"GLOBAL","scopeKey":null},"experienceIds":[]}""")
			.andExpect(status().isBadRequest());
		String created = send(post("/api/admin/memory"), """
			{"draft":{"title":"규칙","content":"본문","scope":"GLOBAL","scopeKey":null},"experienceIds":[]}""")
			.andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(created, "$.id");
		int version = JsonPath.read(created, "$.version");

		send(post("/api/admin/memory/proposals/" + id), "{\"version\":%d,\"action\":\"APPROVE\"}".formatted(version))
			.andExpect(status().isNoContent());
		send(post("/api/admin/memory/proposals/" + id), "{\"version\":%d,\"action\":\"REJECT\"}".formatted(version))
			.andExpect(status().isConflict());
		send(post("/api/admin/memory/" + UUID.randomUUID()), "{\"version\":99,\"action\":\"UNKNOWN\"}")
			.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("approve를 켜면 직접 작성한 기억이 바로 활성화된다")
	void approvesAtOnce() throws Exception {
		String created = send(post("/api/admin/memory"), """
			{"draft":{"title":"바로 승인","content":"본문","scope":"GLOBAL"},"experienceIds":[],"approve":true}""")
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
			.andReturn().getResponse().getContentAsString();
		read("/api/admin/memory").andExpect(jsonPath("$[?(@.title=='바로 승인')].status").value("ACTIVE"));
		read("/api/admin/memory/proposals/" + JsonPath.<String>read(created, "$.id"))
			.andExpect(jsonPath("$.history.length()").value(3)).andExpect(jsonPath("$.history[2].event").value("APPLIED"));
	}

	@Test
	@DisplayName("관리자 토큰이 없으면 401, 에이전트 토큰은 403이고 화면 경로는 공개된다")
	void protectsApiButNotPage() throws Exception {
		mvc.perform(get("/api/admin/memory")).andExpect(status().isUnauthorized());
		UUID agentId = agents.createAgent("memory-" + UUID.randomUUID(), null, Set.of(Permission.MEMORY_READ));
		mvc.perform(get("/api/admin/memory").header(HttpHeaders.AUTHORIZATION,
			"Bearer " + agents.issueToken(agentId, null).token())).andExpect(status().isForbidden());
		mvc.perform(get("/memory")).andExpect(status().is(org.hamcrest.Matchers.not(401)));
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

	@Test
	void reviewRequiresAdminAndCurrentVersion() throws Exception {
		String draft = """
			{"draft":{"title":"첫 규칙","content":"내용","scope":"GLOBAL"}}""";
		String body = send(post("/api/admin/memory"), draft).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		String path = "/api/admin/memory/proposals/" + JsonPath.<String>read(body, "$.id");
		String approve = """
			{"version":1,"action":"APPROVE"}""";
		UUID agent = agents.createAgent("review-" + UUID.randomUUID(), null, Set.of(Permission.MEMORY_READ));
		mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + agents.issueToken(agent, null).token())
			.contentType(MediaType.APPLICATION_JSON).content(approve)).andExpect(status().is4xxClientError());
		read(path).andExpect(status().isOk()).andExpect(jsonPath("$.outputs[0].title").value("첫 규칙"));
		send(post(path + "/revision"), """
			{"version":1,"draft":{"title":"수정","content":"내용","scope":"GLOBAL"}}""")
			.andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
		send(post(path), approve).andExpect(status().isConflict());
		send(post(path), approve.replace("1", "2")).andExpect(status().isNoContent());
		read(path).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
	}
}
