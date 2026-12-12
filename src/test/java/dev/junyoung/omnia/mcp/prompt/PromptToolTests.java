package dev.junyoung.omnia.mcp.prompt;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.registry.AssetAdministration;
import dev.junyoung.omnia.registry.AssetType;
import dev.junyoung.omnia.registry.PublishAssetCommand;
import dev.junyoung.omnia.registry.RegisterAssetCommand;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("prompt 도구 호출")
class PromptToolTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration agents;

	@Autowired
	AssetAdministration assets;

	private record TestAgent(UUID id, String token) {
	}

	private TestAgent agent() {
		UUID id = agents.createAgent("prompt-" + UUID.randomUUID(), null, Set.of());
		return new TestAgent(id, agents.issueToken(id, null).token());
	}

	private UUID prompt(String name, String description, String body) {
		return assets.register(new RegisterAssetCommand(AssetType.PROMPT, name, description, body));
	}

	@Test
	@DisplayName("prompt_list는 허용된 프롬프트만 이름·설명·버전으로 돌려주고 본문은 돌려주지 않는다")
	void listReturnsAllowedPromptsWithoutBody() throws Exception {
		TestAgent agent = agent();
		assets.grantAccess(agent.id(), prompt("tool-list-a", "첫째", "본문 A"));
		prompt("tool-list-hidden", "숨김", "본문 숨김");

		call(agent, "prompt_list", "{}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.prompts.length()").value(1))
			.andExpect(jsonPath("$.result.structuredContent.prompts[0].name").value("tool-list-a"))
			.andExpect(jsonPath("$.result.structuredContent.prompts[0].description").value("첫째"))
			.andExpect(jsonPath("$.result.structuredContent.prompts[0].version").value(1))
			.andExpect(jsonPath("$.result.structuredContent.prompts[0].body").doesNotExist());
	}

	@Test
	@DisplayName("설명이 없는 프롬프트는 description 없이 나온다")
	void listOmitsMissingDescription() throws Exception {
		TestAgent agent = agent();
		assets.grantAccess(agent.id(), prompt("tool-list-nodesc", null, "본문"));

		call(agent, "prompt_list", "{}")
			.andExpect(jsonPath("$.result.structuredContent.prompts[0].name").value("tool-list-nodesc"))
			.andExpect(jsonPath("$.result.structuredContent.prompts[0].description").doesNotExist());
	}

	@Test
	@DisplayName("허용된 프롬프트가 없으면 목록이 비어 있다")
	void listIsEmptyWithoutAccess() throws Exception {
		prompt("tool-list-none", "설명", "본문");

		call(agent(), "prompt_list", "{}")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.prompts.length()").value(0));
	}

	@Test
	@DisplayName("prompt_get은 최신 버전의 본문과 버전을 돌려준다")
	void getReturnsLatestVersion() throws Exception {
		TestAgent agent = agent();
		UUID assetId = prompt("tool-get", "설명", "v1");
		assets.publish(new PublishAssetCommand(assetId, "v2 본문"));
		assets.grantAccess(agent.id(), assetId);

		call(agent, "prompt_get", """
			{"name":"tool-get"}""")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.name").value("tool-get"))
			.andExpect(jsonPath("$.result.structuredContent.version").value(2))
			.andExpect(jsonPath("$.result.structuredContent.body").value("v2 본문"));
	}

	@Test
	@DisplayName("허용되지 않은 프롬프트와 없는 이름은 같은 도구 오류이다")
	void deniedAndUnknownLookTheSame() throws Exception {
		TestAgent agent = agent();
		prompt("tool-get-denied", "설명", "본문");

		String denied = call(agent, "prompt_get", """
			{"name":"tool-get-denied"}""")
			.andExpect(jsonPath("$.result.isError").value(true))
			.andReturn().getResponse().getContentAsString();
		String unknown = call(agent, "prompt_get", """
			{"name":"tool-get-unknown"}""")
			.andExpect(jsonPath("$.result.isError").value(true))
			.andReturn().getResponse().getContentAsString();

		assertThat(denied.replace("tool-get-denied", "X"))
			.isEqualTo(unknown.replace("tool-get-unknown", "X"));
	}

	@Test
	@DisplayName("접근을 회수하면 prompt_get이 도구 오류가 된다")
	void revokedAccessIsToolError() throws Exception {
		TestAgent agent = agent();
		UUID assetId = prompt("tool-get-revoked", "설명", "본문");
		assets.grantAccess(agent.id(), assetId);
		assets.revokeAccess(agent.id(), assetId);

		call(agent, "prompt_get", """
			{"name":"tool-get-revoked"}""")
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("name이 빠지면 도구 오류이다")
	void missingNameIsToolError() throws Exception {
		call(agent(), "prompt_get", "{}")
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("토큰이 없으면 호출할 수 없다")
	void rejectsMissingToken() throws Exception {
		mvc.perform(post("/mcp")
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
				.content("""
					{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"prompt_list","arguments":{}}}"""))
			.andExpect(status().isUnauthorized());
	}

	private ResultActions call(TestAgent agent, String tool, String arguments) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token())
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content("""
				{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"%s","arguments":%s}}"""
				.formatted(tool, arguments)));
	}
}
