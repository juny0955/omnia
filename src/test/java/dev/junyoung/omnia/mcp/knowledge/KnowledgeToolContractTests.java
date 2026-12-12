package dev.junyoung.omnia.mcp.knowledge;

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
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("knowledge 도구 계약")
class KnowledgeToolContractTests {

	private static final String LIST_TOOLS = """
		{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}
		""";

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Test
	@DisplayName("도구 목록에 세 도구가 이름과 설명과 함께 노출된다")
	void listsToolsWithNameAndDescription() throws Exception {
		List<Map<String, Object>> tools = tools().stream()
			.filter(tool -> ((String) tool.get("name")).startsWith("knowledge_")).toList();

		assertThat(tools).extracting(tool -> tool.get("name"))
			.containsExactlyInAnyOrder("knowledge_search", "knowledge_get", "knowledge_tags");
		assertThat(tools).allSatisfy(tool -> assertThat((String) tool.get("description")).isNotBlank());
	}

	@Test
	@DisplayName("세 도구 모두 읽기 전용이며 멱등하다")
	void allAreReadOnlyAndIdempotent() throws Exception {
		for (String name : List.of("knowledge_search", "knowledge_get", "knowledge_tags")) {
			assertThat(annotations(name))
				.containsEntry("readOnlyHint", true)
				.containsEntry("destructiveHint", false)
				.containsEntry("idempotentHint", true)
				.containsEntry("openWorldHint", false);
		}
	}

	@Test
	@DisplayName("knowledge_search의 입력은 모두 선택이다")
	void searchInputsAreOptional() throws Exception {
		Map<String, Object> input = schema("knowledge_search", "inputSchema");

		assertThat(properties(input)).containsOnlyKeys("query", "tag", "limit");
		assertThat(required(input)).isNullOrEmpty();
	}

	@Test
	@DisplayName("knowledge_get은 id만 필수로 받는다")
	void getRequiresOnlyId() throws Exception {
		Map<String, Object> input = schema("knowledge_get", "inputSchema");

		assertThat(properties(input)).containsOnlyKeys("id");
		assertThat(required(input)).containsExactly("id");
	}

	@Test
	@DisplayName("knowledge_tags는 입력이 없다")
	void tagsTakesNoInput() throws Exception {
		assertThat(properties(schema("knowledge_tags", "inputSchema"))).isNullOrEmpty();
	}

	@Test
	@DisplayName("출력 스키마가 검색 결과와 문서와 태그 목록의 모양을 가진다")
	void outputShapes() throws Exception {
		assertThat(properties(schema("knowledge_search", "outputSchema"))).containsOnlyKeys("documents");
		assertThat(properties(schema("knowledge_tags", "outputSchema"))).containsOnlyKeys("tags");
		assertThat(properties(schema("knowledge_get", "outputSchema")))
			.containsOnlyKeys("id", "title", "summary", "body", "bodyLength", "tags", "metadata",
				"version", "createdAt", "updatedAt", "links");
	}

	private List<Map<String, Object>> tools() throws Exception {
		UUID agentId = administration.createAgent("contract-" + UUID.randomUUID(), null, Set.of(Permission.KNOWLEDGE_READ));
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
