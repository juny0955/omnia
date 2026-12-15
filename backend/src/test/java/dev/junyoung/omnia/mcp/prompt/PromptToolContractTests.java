package dev.junyoung.omnia.mcp.prompt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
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
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.administration.AgentAdministration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("prompt 도구 계약")
class PromptToolContractTests {

	private static final String LIST_TOOLS = """
		{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}
		""";

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Test
	@DisplayName("도구 목록에 두 도구가 이름과 설명과 함께 노출된다")
	void listsToolsWithNameAndDescription() throws Exception {
		List<Map<String, Object>> tools = tools().stream()
			.filter(tool -> ((String) tool.get("name")).startsWith("prompt_")).toList();

		assertThat(tools).extracting(tool -> tool.get("name"))
			.containsExactlyInAnyOrder("prompt_list", "prompt_get");
		assertThat(tools).allSatisfy(tool -> assertThat((String) tool.get("description")).isNotBlank());
	}

	@Test
	@DisplayName("두 도구 모두 읽기 전용이며 멱등하다")
	void allAreReadOnlyAndIdempotent() throws Exception {
		for (String name : List.of("prompt_list", "prompt_get")) {
			assertThat(annotations(name))
				.containsEntry("readOnlyHint", true)
				.containsEntry("destructiveHint", false)
				.containsEntry("idempotentHint", true)
				.containsEntry("openWorldHint", false);
		}
	}

	@Test
	@DisplayName("prompt_list는 입력이 없다")
	void listTakesNoInput() throws Exception {
		assertThat(properties(schema("prompt_list", "inputSchema"))).isNullOrEmpty();
	}

	@Test
	@DisplayName("prompt_get은 name만 필수로 받는다")
	void getRequiresOnlyName() throws Exception {
		Map<String, Object> input = schema("prompt_get", "inputSchema");

		assertThat(properties(input)).containsOnlyKeys("name");
		assertThat(required(input)).containsExactly("name");
	}

	@Test
	@DisplayName("출력 스키마가 목록과 프롬프트의 모양을 가진다")
	void outputShapes() throws Exception {
		assertThat(properties(schema("prompt_list", "outputSchema"))).containsOnlyKeys("prompts");
		assertThat(properties(schema("prompt_get", "outputSchema"))).containsOnlyKeys("name", "version", "body");
	}

	@Test
	@DisplayName("스키마는 $ref를 쓰지 않는다")
	void schemasAvoidRefs() throws Exception {
		for (String name : List.of("prompt_list", "prompt_get")) {
			assertThat(schema(name, "inputSchema").toString()).doesNotContain("$ref", "$defs");
		}
	}

	private List<Map<String, Object>> tools() throws Exception {
		UUID agentId = administration.createAgent("contract-" + UUID.randomUUID(), null, Set.of());
		String token = administration.issueToken(agentId, null).token();
		String body = mvc.perform(post("/mcp")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
				.content(LIST_TOOLS))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.result.tools");
	}

	private Map<String, Object> tool(String name) throws Exception {
		return tools().stream().filter(tool -> name.equals(tool.get("name"))).findFirst().orElseThrow();
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> schema(String tool, String key) throws Exception {
		return (Map<String, Object>) tool(tool).get(key);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> annotations(String tool) throws Exception {
		return (Map<String, Object>) tool(tool).get("annotations");
	}

	@SuppressWarnings("unchecked")
	private List<String> required(Map<String, Object> schema) {
		return (List<String>) schema.get("required");
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> properties(Map<String, Object> schema) {
		return (Map<String, Object>) schema.get("properties");
	}
}
