package dev.junyoung.omnia.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.registry.AssetAdministration;
import dev.junyoung.omnia.registry.AssetReader;
import dev.junyoung.omnia.registry.AssetType;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 프롬프트 등록과 게시, 접근")
class PromptAdminApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	@Autowired
	AgentAdministration agents;

	@Autowired
	AssetReader reader;

	@Autowired
	AssetAdministration assets;

	private String adminAuth() {
		return "Bearer " + adminTokens.issue().token();
	}

	@Test
	@DisplayName("프롬프트를 등록하고 새 버전을 게시한 뒤 접근을 허용하면 에이전트가 최신 본문을 읽는다")
	void registersPublishesAndGrantsAccess() throws Exception {
		String id = register("admin-flow", "설명", "v1 본문")
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String assetId = JsonPath.read(id, "$.id");

		publish(assetId, "v2 본문")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.version").value(2))
			.andExpect(jsonPath("$.created").value(true));
		UUID agentId = agents.createAgent("admin-flow-" + UUID.randomUUID(), null, Set.of());
		mvc.perform(put("/api/admin/prompts/" + assetId + "/access/" + agentId)
				.header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isNoContent());

		var content = reader.get(agentId, AssetType.PROMPT, "admin-flow");
		assertThat(content.version()).isEqualTo(2);
		assertThat(content.body()).isEqualTo("v2 본문");
	}

	@Test
	@DisplayName("목록은 id와 이름과 설명과 최신 버전을 이름순으로 돌려주고 본문은 돌려주지 않는다")
	void listsPrompts() throws Exception {
		register("admin-list-b", "둘째", "b").andExpect(status().isCreated());
		String first = register("admin-list-a", null, "a").andReturn().getResponse().getContentAsString();
		publish(JsonPath.read(first, "$.id"), "a2").andExpect(status().isCreated());

		mvc.perform(get("/api/admin/prompts").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.name=='admin-list-a')].version").value(2))
			.andExpect(jsonPath("$[?(@.name=='admin-list-a')].id").value(JsonPath.<String>read(first, "$.id")))
			.andExpect(jsonPath("$[?(@.name=='admin-list-b')].description").value("둘째"))
			.andExpect(jsonPath("$[0].body").doesNotExist());
	}

	@Test
	@DisplayName("최신 버전과 같은 본문을 게시하면 200이고 버전이 그대로다")
	void publishSameBodyReturnsOk() throws Exception {
		String assetId = JsonPath.read(
			register("admin-same", null, "본문").andReturn().getResponse().getContentAsString(), "$.id");

		publish(assetId, "본문")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1))
			.andExpect(jsonPath("$.created").value(false));
	}

	@Test
	@DisplayName("접근을 회수하면 에이전트가 더 이상 읽을 수 없고 반복해도 204이다")
	void revokesAccess() throws Exception {
		String assetId = JsonPath.read(
			register("admin-revoke", null, "본문").andReturn().getResponse().getContentAsString(), "$.id");
		UUID agentId = agents.createAgent("admin-revoke-" + UUID.randomUUID(), null, Set.of());
		String path = "/api/admin/prompts/" + assetId + "/access/" + agentId;
		mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNoContent());
		mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNoContent());

		mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNoContent());
		mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNoContent());

		assertThat(reader.list(agentId, AssetType.PROMPT)).isEmpty();
	}

	@Test
	@DisplayName("이름이 규칙에 맞지 않거나 본문이 비면 400")
	void rejectsInvalidInput() throws Exception {
		register("Invalid Name", null, "본문").andExpect(status().isBadRequest());
		register("admin-blank", null, "  ").andExpect(status().isBadRequest());
		String assetId = JsonPath.read(
			register("admin-bad-body", null, "본문").andReturn().getResponse().getContentAsString(), "$.id");
		publish(assetId, " ").andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("같은 이름은 409")
	void returnsConflict() throws Exception {
		register("admin-dup", null, "본문").andExpect(status().isCreated());

		register("admin-dup", null, "다른 본문").andExpect(status().isConflict());
	}

	@Test
	@DisplayName("없는 프롬프트는 404")
	void returnsNotFound() throws Exception {
		UUID missing = UUID.randomUUID();
		UUID agentId = agents.createAgent("admin-missing-" + UUID.randomUUID(), null, Set.of());

		publish(missing.toString(), "본문").andExpect(status().isNotFound());
		mvc.perform(put("/api/admin/prompts/" + missing + "/access/" + agentId)
			.header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNotFound());
		mvc.perform(delete("/api/admin/prompts/" + missing + "/access/" + agentId)
			.header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("없는 에이전트에는 접근을 허용할 수 없고 행도 남지 않는다")
	void grantRejectsUnknownAgent() throws Exception {
		String assetId = JsonPath.read(
			register("admin-grant-unknown", null, "본문").andReturn().getResponse().getContentAsString(), "$.id");
		UUID unknown = UUID.randomUUID();

		mvc.perform(put("/api/admin/prompts/" + assetId + "/access/" + unknown)
			.header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNotFound());

		assertThat(assets.listAccess(UUID.fromString(assetId))).isEmpty();
	}

	@Test
	@DisplayName("없는 에이전트의 프롬프트 목록은 404")
	void agentPromptsRejectsUnknownAgent() throws Exception {
		mvc.perform(get("/api/admin/agents/" + UUID.randomUUID() + "/prompts")
			.header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("에이전트별 프롬프트 목록은 허용된 것만 최신 버전으로 돌려준다")
	void listsPromptsOfAgent() throws Exception {
		UUID agentId = agents.createAgent("admin-agent-prompts-" + UUID.randomUUID(), null, Set.of());
		String allowed = JsonPath.read(
			register("admin-ap-allowed", "허용", "v1").andReturn().getResponse().getContentAsString(), "$.id");
		register("admin-ap-hidden", "숨김", "본문").andExpect(status().isCreated());
		publish(allowed, "v2").andExpect(status().isCreated());
		mvc.perform(put("/api/admin/prompts/" + allowed + "/access/" + agentId)
			.header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNoContent());

		mvc.perform(get("/api/admin/agents/" + agentId + "/prompts").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(allowed))
			.andExpect(jsonPath("$[0].name").value("admin-ap-allowed"))
			.andExpect(jsonPath("$[0].version").value(2))
			.andExpect(jsonPath("$[0].body").doesNotExist());
	}

	@Test
	@DisplayName("허용된 프롬프트가 없는 에이전트의 목록은 비어 있다")
	void listsNothingForAgentWithoutAccess() throws Exception {
		UUID agentId = agents.createAgent("admin-agent-none-" + UUID.randomUUID(), null, Set.of());
		register("admin-ap-none", null, "본문").andExpect(status().isCreated());

		mvc.perform(get("/api/admin/agents/" + agentId + "/prompts").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	@DisplayName("프롬프트의 접근 목록은 허용된 에이전트의 id와 이름과 허용 시각을 돌려준다")
	void listsAccessOfPrompt() throws Exception {
		String assetId = JsonPath.read(
			register("admin-access-list", null, "본문").andReturn().getResponse().getContentAsString(), "$.id");
		UUID agentId = agents.createAgent("admin-access-agent", null, Set.of());
		UUID unknown = UUID.randomUUID();
		mvc.perform(put("/api/admin/prompts/" + assetId + "/access/" + agentId)
			.header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNoContent());
		assets.grantAccess(unknown, UUID.fromString(assetId));

		mvc.perform(get("/api/admin/prompts/" + assetId + "/access").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[?(@.agentId=='" + agentId + "')].agentName").value("admin-access-agent"))
			.andExpect(jsonPath("$[?(@.agentId=='" + agentId + "')].grantedAt").isNotEmpty())
			.andExpect(jsonPath("$[?(@.agentId=='" + unknown + "')].agentName").value(org.hamcrest.Matchers.contains((Object) null)));
	}

	@Test
	@DisplayName("접근이 없는 프롬프트의 접근 목록은 비어 있고 없는 프롬프트는 404")
	void accessListEmptyAndNotFound() throws Exception {
		String assetId = JsonPath.read(
			register("admin-access-empty", null, "본문").andReturn().getResponse().getContentAsString(), "$.id");

		mvc.perform(get("/api/admin/prompts/" + assetId + "/access").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/admin/prompts/" + UUID.randomUUID() + "/access")
			.header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("인증이 없으면 401이고 에이전트 토큰이면 403")
	void requiresAdminAuthentication() throws Exception {
		mvc.perform(get("/api/admin/prompts")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/admin/prompts/" + UUID.randomUUID() + "/access")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/admin/agents/" + UUID.randomUUID() + "/prompts")).andExpect(status().isUnauthorized());

		UUID agentId = agents.createAgent("admin-auth-" + UUID.randomUUID(), null, Set.of());
		IssuedToken agent = agents.issueToken(agentId, null);
		mvc.perform(get("/api/admin/prompts").header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token()))
			.andExpect(status().isForbidden());
	}

	private ResultActions register(String name, String description, String body) throws Exception {
		String json = """
			{"name":%s,"description":%s,"body":%s}""".formatted(quote(name), quote(description), quote(body));
		return mvc.perform(post("/api/admin/prompts").header(HttpHeaders.AUTHORIZATION, adminAuth())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions publish(String assetId, String body) throws Exception {
		return mvc.perform(post("/api/admin/prompts/" + assetId + "/versions")
			.header(HttpHeaders.AUTHORIZATION, adminAuth())
			.contentType(MediaType.APPLICATION_JSON).content("{\"body\":" + quote(body) + "}"));
	}

	private static String quote(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}
}
