package dev.junyoung.omnia.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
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
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: LLM provider와 모델")
class LlmAdminApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	private String adminAuth() {
		return "Bearer " + adminTokens.issue().token();
	}

	private ResultActions json(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
		String body) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, adminAuth())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions registerProvider(String name, String apiKey) throws Exception {
		return json(post("/api/admin/llm/providers"), """
			{"name":"%s","apiType":"OPENAI_COMPATIBLE","baseUrl":"https://api.example.com/v1","apiKey":"%s"}
			""".formatted(name, apiKey));
	}

	private String providerId(String name, String apiKey) throws Exception {
		String body = registerProvider(name, apiKey).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	@Test
	@DisplayName("provider와 모델을 등록하고 조회하면 API 키는 마스킹되어 나온다")
	void registersProviderAndModel() throws Exception {
		String providerId = providerId("api-flow", "sk-secret-value-9876");
		json(post("/api/admin/llm/providers/" + providerId + "/models"), "{\"modelIdentifier\":\"deepseek-chat\"}")
			.andExpect(status().isCreated());

		String providers = mvc.perform(get("/api/admin/llm/providers").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> mine = JsonPath.read(providers, "$[?(@.name == 'api-flow')]");
		assertThat(mine).singleElement().satisfies(p -> {
			assertThat(p).containsEntry("maskedApiKey", "****9876").containsEntry("enabled", true);
			assertThat(p).doesNotContainKey("apiKey");
		});
		assertThat(providers).doesNotContain("sk-secret-value");

		String models = mvc.perform(get("/api/admin/llm/providers/" + providerId + "/models")
				.header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat((String) JsonPath.read(models, "$[0].modelIdentifier")).isEqualTo("deepseek-chat");
	}

	@Test
	@DisplayName("키 없이 등록하면 조회 응답에 키 없음이 표시된다")
	void registersWithoutKey() throws Exception {
		json(post("/api/admin/llm/providers"), "{\"name\":\"api-no-key\",\"apiType\":\"OPENAI_COMPATIBLE\"}")
			.andExpect(status().isCreated());
		String providers = mvc.perform(get("/api/admin/llm/providers").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> mine = JsonPath.read(providers, "$[?(@.name == 'api-no-key')]");
		assertThat(mine).singleElement().satisfies(p -> assertThat(p).containsEntry("maskedApiKey", null));
	}

	@Test
	@DisplayName("provider를 수정하고 키를 교체하고 삭제한다")
	void updatesReplacesAndDeletes() throws Exception {
		String providerId = providerId("api-update", "sk-old-key-1111");

		json(put("/api/admin/llm/providers/" + providerId),
			"{\"name\":\"api-update-2\",\"baseUrl\":null,\"enabled\":false}").andExpect(status().isNoContent());
		json(put("/api/admin/llm/providers/" + providerId + "/api-key"), "{\"apiKey\":\"sk-new-key-2222\"}")
			.andExpect(status().isNoContent());

		String providers = mvc.perform(get("/api/admin/llm/providers").header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> mine = JsonPath.read(providers, "$[?(@.name == 'api-update-2')]");
		assertThat(mine).singleElement().satisfies(p ->
			assertThat(p).containsEntry("maskedApiKey", "****2222").containsEntry("enabled", false));

		mvc.perform(delete("/api/admin/llm/providers/" + providerId).header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isNoContent());
	}

	@Test
	@DisplayName("모델을 수정하고 삭제한다")
	void updatesAndDeletesModel() throws Exception {
		String providerId = providerId("api-model", "sk-aaaaaaaaaa");
		String created = json(post("/api/admin/llm/providers/" + providerId + "/models"), "{\"modelIdentifier\":\"m1\"}")
			.andReturn().getResponse().getContentAsString();
		String modelId = JsonPath.read(created, "$.id");

		json(put("/api/admin/llm/models/" + modelId), "{\"modelIdentifier\":\"m2\",\"enabled\":false}")
			.andExpect(status().isNoContent());
		mvc.perform(delete("/api/admin/llm/models/" + modelId).header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isNoContent());
	}

	@Test
	@DisplayName("같은 이름의 provider는 409다")
	void duplicateProviderIsConflict() throws Exception {
		registerProvider("api-dup", "sk-aaaaaaaaaa").andExpect(status().isCreated());

		registerProvider("api-dup", "sk-bbbbbbbbbb").andExpect(status().isConflict());
	}

	@Test
	@DisplayName("모델이 남은 provider를 삭제하면 409다")
	void deleteProviderWithModelsIsConflict() throws Exception {
		String providerId = providerId("api-inuse", "sk-aaaaaaaaaa");
		json(post("/api/admin/llm/providers/" + providerId + "/models"), "{\"modelIdentifier\":\"m1\"}")
			.andExpect(status().isCreated());

		mvc.perform(delete("/api/admin/llm/providers/" + providerId).header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isConflict());
	}

	@Test
	@DisplayName("없는 provider와 모델은 404다")
	void unknownIsNotFound() throws Exception {
		UUID unknown = UUID.randomUUID();

		json(post("/api/admin/llm/providers/" + unknown + "/models"), "{\"modelIdentifier\":\"m1\"}")
			.andExpect(status().isNotFound());
		json(put("/api/admin/llm/models/" + unknown), "{\"modelIdentifier\":\"m1\",\"enabled\":true}")
			.andExpect(status().isNotFound());
		mvc.perform(delete("/api/admin/llm/models/" + unknown).header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("잘못된 입력은 400이다")
	void invalidInputIsBadRequest() throws Exception {
		registerProvider(" ", "sk-aaaaaaaaaa").andExpect(status().isBadRequest());
		json(post("/api/admin/llm/providers"), "{\"name\":\"api-bad-type\",\"apiType\":\"UNKNOWN\",\"apiKey\":\"sk-a\"}")
			.andExpect(status().isBadRequest());
		String providerId = providerId("api-bad-enabled", "sk-aaaaaaaaaa");
		json(put("/api/admin/llm/providers/" + providerId), "{\"name\":\"api-bad-enabled\"}")
			.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("관리자 인증 없이는 접근할 수 없다")
	void requiresAdminAuth() throws Exception {
		mvc.perform(get("/api/admin/llm/providers")).andExpect(status().isUnauthorized());
	}
}
