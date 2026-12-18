package dev.junyoung.omnia.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.agent.authentication.AgentAuthentication;
import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 에이전트 등록과 토큰")
class AgentAdminApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	@Autowired
	AgentAdministration administration;

	@Autowired
	AgentAuthentication authentication;

	private String adminAuth() {
		return "Bearer " + adminTokens.issue().token();
	}

	@Test
	@DisplayName("에이전트를 만들고 토큰을 발급하면 그 토큰으로 인증된다")
	void createsAgentAndIssuesWorkingToken() throws Exception {
		String agentBody = createAgent("vps-agent", "[\"ingestion:submit\"]")
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String agentId = JsonPath.read(agentBody, "$.id");

		String tokenBody = issueToken(agentId, null)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.startsWith("omn_")))
			.andExpect(jsonPath("$.expiresAt").doesNotExist())
			.andReturn().getResponse().getContentAsString();
		String token = JsonPath.read(tokenBody, "$.token");

		AuthenticatedAgent agent = authentication.authenticate(token).orElseThrow();
		assertThat(agent.agentId()).isEqualTo(UUID.fromString(agentId));
		assertThat(agent.permissions()).containsExactly(Permission.INGESTION_SUBMIT);
	}

	@Test
	@DisplayName("권한 없이도 에이전트를 만들 수 있다")
	void createsAgentWithoutPermissions() throws Exception {
		mvc.perform(post("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, adminAuth())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"viewer\"}"))
			.andExpect(status().isCreated());
	}

	@Test
	@DisplayName("expiresInSeconds를 주면 만료 시각이 응답에 포함된다")
	void issuesTokenWithExpiry() throws Exception {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());

		issueToken(agentId.toString(), "{\"expiresInSeconds\":3600}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.expiresAt").exists());
	}

	@Test
	@DisplayName("토큰을 폐기하면 인증에 실패하고 다시 폐기해도 204")
	void revokesToken() throws Exception {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());
		IssuedToken issued = administration.issueToken(agentId, null);

		revoke(issued.credentialId()).andExpect(status().isNoContent());
		revoke(issued.credentialId()).andExpect(status().isNoContent());

		assertThat(authentication.authenticate(issued.token())).isEmpty();
	}

	@Test
	@DisplayName("이름이 비었거나 알 수 없는 권한이면 400")
	void rejectsInvalidInput() throws Exception {
		createAgent(" ", "[]").andExpect(status().isBadRequest());
		createAgent("vps-agent", "[\"nope:nope\"]").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("nope:nope")));
	}

	@Test
	@DisplayName("expiresInSeconds가 0 이하면 400")
	void rejectsNonPositiveExpiry() throws Exception {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());

		issueToken(agentId.toString(), "{\"expiresInSeconds\":0}").andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("없는 에이전트나 토큰이면 404")
	void returnsNotFound() throws Exception {
		issueToken(UUID.randomUUID().toString(), null).andExpect(status().isNotFound());
		revoke(UUID.randomUUID()).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("같은 이름의 에이전트는 409")
	void rejectsDuplicateName() throws Exception {
		createAgent("vps-agent", "[]").andExpect(status().isCreated());

		createAgent("vps-agent", "[]").andExpect(status().isConflict());
	}

	@Test
	@DisplayName("에이전트 목록은 이름 순으로 id와 상태와 권한을 돌려준다")
	void listsAgents() throws Exception {
		UUID beta = administration.createAgent("api-list-beta", null, Set.of());
		UUID alpha = administration.createAgent("api-list-alpha", "첫째",
			Set.of(Permission.KNOWLEDGE_READ, Permission.CURATION_PROCESS));

		String body = mvc.perform(get("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();

		assertThat(agentField(body, "api-list-alpha", "id")).containsExactly(alpha.toString());
		assertThat(agentField(body, "api-list-alpha", "description")).containsExactly("첫째");
		assertThat(agentField(body, "api-list-alpha", "status")).containsExactly("ACTIVE");
		assertThat(JsonPath.<List<List<String>>>read(body, "$[?(@.name=='api-list-alpha')].permissions"))
			.containsExactly(List.of("curation:process", "knowledge:read"));
		assertThat(agentField(body, "api-list-beta", "id")).containsExactly(beta.toString());
		assertThat(JsonPath.<List<List<String>>>read(body, "$[?(@.name=='api-list-beta')].permissions"))
			.containsExactly(List.of());
		List<String> names = JsonPath.read(body, "$[?(@.name =~ /api-list-.*/)].name");
		assertThat(names).containsExactly("api-list-alpha", "api-list-beta");
	}

	private List<String> agentField(String body, String name, String field) {
		return JsonPath.read(body, "$[?(@.name=='" + name + "')]." + field);
	}

	@Test
	@DisplayName("에이전트 목록은 인증이 없으면 401이고 에이전트 토큰이면 403")
	void listRequiresAdminAuthentication() throws Exception {
		mvc.perform(get("/api/admin/agents")).andExpect(status().isUnauthorized());

		UUID agentId = administration.createAgent("api-list-auth", null, Set.of());
		IssuedToken agent = administration.issueToken(agentId, null);
		mvc.perform(get("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token()))
			.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("type을 INTERNAL로 주면 내부 에이전트로 만들고 목록에 유형이 나온다")
	void createsInternalAgent() throws Exception {
		String body = mvc.perform(post("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, adminAuth())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"api-internal\",\"type\":\"INTERNAL\",\"permissions\":[\"curation:process\"]}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String agentId = JsonPath.read(body, "$.id");

		String list = mvc.perform(get("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(list, "$[?(@.id=='" + agentId + "')].type")).containsExactly("INTERNAL");
	}

	@Test
	@DisplayName("type을 생략하면 EXTERNAL이고 알 수 없는 값이면 400")
	void defaultsTypeAndRejectsUnknown() throws Exception {
		String body = createAgent("api-default-type", "[]").andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String agentId = JsonPath.read(body, "$.id");
		String list = mvc.perform(get("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(list, "$[?(@.id=='" + agentId + "')].type")).containsExactly("EXTERNAL");

		mvc.perform(post("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, adminAuth())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"api-bad-type\",\"type\":\"ROBOT\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("ROBOT")));
	}

	@Test
	@DisplayName("내부 에이전트의 토큰 발급은 409")
	void rejectsTokenForInternalAgent() throws Exception {
		UUID agentId = administration.createAgent(AgentType.INTERNAL, "api-internal-token", null, Set.of());

		issueToken(agentId.toString(), null).andExpect(status().isConflict());
	}

	@Test
	@DisplayName("인증이 없으면 401이고 에이전트 토큰이면 403")
	void requiresAdminAuthentication() throws Exception {
		mvc.perform(post("/api/admin/agents").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
			.andExpect(status().isUnauthorized());

		UUID agentId = administration.createAgent("vps-agent", null,
			Set.of(Permission.INGESTION_SUBMIT, Permission.CURATION_PROCESS));
		IssuedToken agent = administration.issueToken(agentId, null);
		mvc.perform(post("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
			.andExpect(status().isForbidden());
	}

	private ResultActions createAgent(String name, String permissionsJson) throws Exception {
		return mvc.perform(post("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, adminAuth())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"" + name + "\",\"permissions\":" + permissionsJson + "}"));
	}

	private ResultActions issueToken(String agentId, String body) throws Exception {
		var request = post("/api/admin/agents/" + agentId + "/tokens")
			.header(HttpHeaders.AUTHORIZATION, adminAuth());
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mvc.perform(request);
	}

	private ResultActions revoke(UUID credentialId) throws Exception {
		return mvc.perform(delete("/api/admin/tokens/" + credentialId).header(HttpHeaders.AUTHORIZATION, adminAuth()));
	}
}
