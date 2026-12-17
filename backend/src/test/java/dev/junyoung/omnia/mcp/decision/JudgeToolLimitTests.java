package dev.junyoung.omnia.mcp.decision;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import dev.junyoung.omnia.decision.internal.settings.DecisionSettingsService;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.Decisions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = {"omnia.mcp.decision.calls-per-minute=2", "omnia.mcp.decision.max-state-chars=50",
	"omnia.mcp.decision.max-text-chars=30", "omnia.mcp.decision.max-options=3"})
@Transactional
@DisplayName("판단 도구의 입력 상한과 호출량 제한")
class JudgeToolLimitTests {

	@MockitoSpyBean DecisionSettingsService settings;

	private static final String SHORT = """
		{"state":"짧은 글","instructions":"질문?"}""";

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@MockitoBean
	Decisions decisions;

	String token;

	@BeforeEach
	void setUp() {
		org.mockito.Mockito.doReturn(true).when(settings).enabled();
		token = newToken();
		doReturn(new BooleanDecision(0.5)).when(decisions).decide(any(), anyString(), any());
	}

	private String newToken() {
		UUID agent = administration.createAgent("limit-" + UUID.randomUUID(), null, Set.of(Permission.DECISION_EVALUATE));
		return administration.issueToken(agent, null).token();
	}

	private ResultActions call(String token, String tool, String arguments) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content("""
				{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"%s","arguments":%s}}"""
				.formatted(tool, arguments)));
	}

	@Test
	@DisplayName("꺼진 도구는 호출량을 차감하지 않는다")
	void disabledDoesNotConsumeQuota() throws Exception {
		org.mockito.Mockito.doReturn(false).when(settings).enabled();
		for (String tool : new String[] {"judge_boolean", "judge_choice", "judge_score"}) {
			String arguments = switch (tool) {
				case "judge_choice" -> "{\"state\":\"x\",\"instructions\":\"q\",\"choices\":{\"a\":\"a\",\"b\":\"b\"}}";
				case "judge_score" -> "{\"state\":\"x\",\"instructions\":\"q\",\"levels\":[\"a\",\"b\"]}";
				default -> SHORT;
			};
			call(token, tool, arguments).andExpect(jsonPath("$.result.isError").value(true))
				.andExpect(jsonPath("$.result.content[0].text").value(containsString("판단 모델이 꺼져 있습니다. 직접 판단하세요.")));
		}
		verifyNoInteractions(decisions);
		org.mockito.Mockito.doReturn(true).when(settings).enabled();
		call(token, "judge_boolean", SHORT).andExpect(jsonPath("$.result.isError").value(false));
		call(token, "judge_boolean", SHORT).andExpect(jsonPath("$.result.isError").value(false));
	}

	@Test
	@DisplayName("에이전트의 호출이 분당 한도를 넘으면 도구 오류이고 판단을 호출하지 않는다")
	void rejectsOverRateLimit() throws Exception {
		call(token, "judge_boolean", SHORT).andExpect(jsonPath("$.result.isError").value(false));
		call(token, "judge_boolean", SHORT).andExpect(jsonPath("$.result.isError").value(false));

		call(token, "judge_boolean", SHORT)
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("호출량 제한")))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("초 뒤에")));

		verify(decisions, times(2)).decide(any(), anyString(), any());
	}

	@Test
	@DisplayName("호출량은 에이전트마다 따로 센다")
	void countsPerAgent() throws Exception {
		call(token, "judge_boolean", SHORT);
		call(token, "judge_boolean", SHORT);
		call(token, "judge_boolean", SHORT).andExpect(jsonPath("$.result.isError").value(true));

		call(newToken(), "judge_boolean", SHORT).andExpect(jsonPath("$.result.isError").value(false));
	}

	@Test
	@DisplayName("입력 오류로 거부된 요청은 호출량으로 세지 않는다")
	void invalidRequestsDoNotConsumeQuota() throws Exception {
		for (int i = 0; i < 5; i++) {
			call(token, "judge_boolean", """
				{"state":" ","instructions":"q"}""").andExpect(jsonPath("$.result.isError").value(true));
		}

		call(token, "judge_boolean", SHORT).andExpect(jsonPath("$.result.isError").value(false));
		call(token, "judge_boolean", SHORT).andExpect(jsonPath("$.result.isError").value(false));
	}

	@Test
	@DisplayName("글자 수 상한을 넘는 입력은 도구 오류이고 상한과 같으면 통과한다")
	void enforcesLengthLimits() throws Exception {
		call(token, "judge_boolean", """
			{"state":"%s","instructions":"q"}""".formatted("가".repeat(51)))
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("state")));
		call(token, "judge_boolean", """
			{"state":"x","instructions":"%s"}""".formatted("가".repeat(31)))
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("instructions")));
		call(token, "judge_boolean", """
			{"state":"x","instructions":"q","trueCriteria":"%s"}""".formatted("가".repeat(31)))
			.andExpect(jsonPath("$.result.isError").value(true));
		verifyNoInteractions(decisions);

		call(token, "judge_boolean", """
			{"state":"%s","instructions":"%s"}""".formatted("가".repeat(50), "나".repeat(30)))
			.andExpect(jsonPath("$.result.isError").value(false));
	}

	@Test
	@DisplayName("선택지와 단계의 개수와 설명 길이에도 상한이 있다")
	void enforcesOptionLimits() throws Exception {
		call(token, "judge_choice", """
			{"state":"x","instructions":"q","choices":{"a":"1","b":"2","c":"3","d":"4"}}""")
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("choices")));
		call(token, "judge_choice", """
			{"state":"x","instructions":"q","choices":{"a":"%s","b":"2"}}""".formatted("가".repeat(31)))
			.andExpect(jsonPath("$.result.isError").value(true));
		call(token, "judge_score", """
			{"state":"x","instructions":"q","levels":["a","b","c","d"]}""")
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("levels")));
		call(token, "judge_score", """
			{"state":"x","instructions":"q","levels":["a","%s"]}""".formatted("가".repeat(31)))
			.andExpect(jsonPath("$.result.isError").value(true));

		verifyNoInteractions(decisions);
	}
}
