package dev.junyoung.omnia.mcp;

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
import dev.junyoung.omnia.agent.AgentAdministration;
import dev.junyoung.omnia.agent.Permission;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("inbox_submit 도구 계약")
class InboxToolContractTests {

	private static final String LIST_TOOLS = """
		{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}
		""";

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Test
	@DisplayName("도구 목록에 이름과 설명이 노출된다")
	void listsToolWithNameAndDescription() throws Exception {
		listTools()
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.tools[?(@.name == 'inbox_submit')]").exists())
			.andExpect(jsonPath("$.result.tools[?(@.name == 'inbox_submit')].description").isNotEmpty());
	}

	@Test
	@DisplayName("content만 필수이고 submittedBy는 입력으로 받지 않는다")
	void onlyContentIsRequired() throws Exception {
		listTools()
			.andExpect(jsonPath("$.result.tools[0].inputSchema.required.length()").value(1))
			.andExpect(jsonPath("$.result.tools[0].inputSchema.required[0]").value("content"))
			.andExpect(jsonPath("$.result.tools[0].inputSchema.properties.submittedBy").doesNotExist())
			.andExpect(jsonPath("$.result.tools[0].inputSchema.properties.title").exists())
			.andExpect(jsonPath("$.result.tools[0].inputSchema.properties.contentType").exists())
			.andExpect(jsonPath("$.result.tools[0].inputSchema.properties.metadata").exists());
	}

	@Test
	@DisplayName("쓰기 도구이며 파괴적이지 않고 멱등하지 않다")
	void declaresAnnotations() throws Exception {
		listTools()
			.andExpect(jsonPath("$.result.tools[0].annotations.readOnlyHint").value(false))
			.andExpect(jsonPath("$.result.tools[0].annotations.destructiveHint").value(false))
			.andExpect(jsonPath("$.result.tools[0].annotations.idempotentHint").value(false))
			.andExpect(jsonPath("$.result.tools[0].annotations.openWorldHint").value(false));
	}

	@Test
	@DisplayName("출력은 id와 status를 가진다")
	void declaresOutputSchema() throws Exception {
		listTools()
			.andExpect(jsonPath("$.result.tools[0].outputSchema.properties.id").exists())
			.andExpect(jsonPath("$.result.tools[0].outputSchema.properties.status").exists());
	}

	private ResultActions listTools() throws Exception {
		UUID agentId = administration.createAgent("tool-" + UUID.randomUUID(), null, Set.of(Permission.INGESTION_SUBMIT));
		String token = administration.issueToken(agentId, null).token();
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content(LIST_TOOLS));
	}
}
