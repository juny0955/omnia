package dev.junyoung.omnia.mcp.decision;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.BooleanQuestion;
import dev.junyoung.omnia.decision.ChoiceDecision;
import dev.junyoung.omnia.decision.ChoiceQuestion;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.decision.Decisions;
import dev.junyoung.omnia.decision.Policy;
import dev.junyoung.omnia.decision.ScoreDecision;
import dev.junyoung.omnia.decision.ScoreQuestion;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("판단 도구 호출")
class JudgeToolTests {

	@MockitoSpyBean DecisionSettingsService settings;
	@BeforeEach void enableDecision() { org.mockito.Mockito.doReturn(true).when(settings).enabled(); }

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@MockitoBean
	Decisions decisions;

	UUID agentId;
	String token;

	private void agentWith(Set<Permission> permissions) {
		agentId = administration.createAgent("judge-" + UUID.randomUUID(), null, permissions);
		token = administration.issueToken(agentId, null).token();
	}

	private ResultActions call(String tool, String arguments) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content("""
				{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"%s","arguments":%s}}"""
				.formatted(tool, arguments)));
	}

	@Test
	@DisplayName("도구 목록에 유형별 세 도구가 나오고 필요한 인자가 필수로 표시된다")
	void listsThreeTools() throws Exception {
		agentWith(Set.of(Permission.DECISION_EVALUATE));

		mvc.perform(post("/mcp")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
				.content("""
					{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.tools[?(@.name=='judge_boolean')]").exists())
			.andExpect(jsonPath("$.result.tools[?(@.name=='judge_choice')].inputSchema.required[0]").value("state"))
			.andExpect(jsonPath("$.result.tools[?(@.name=='judge_choice')].inputSchema.required[2]").value("choices"))
			.andExpect(jsonPath("$.result.tools[?(@.name=='judge_score')].inputSchema.required[2]").value("levels"));
	}

	@Test
	@DisplayName("judge_boolean은 질문과 기준을 mcp.adhoc 정책으로 판단하고 참일 확률을 돌려준다")
	void judgeBoolean() throws Exception {
		agentWith(Set.of(Permission.DECISION_EVALUATE));
		doReturn(new BooleanDecision(0.62)).when(decisions).decide(any(), anyString(), any());

		call("judge_boolean", """
			{"state":"본문","instructions":"스팸인가?","trueCriteria":"광고","falseCriteria":"대화"}""")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.probability").value(0.62));

		verify(decisions).decide(eq(new Policy<>("mcp.adhoc", new BooleanQuestion("스팸인가?", "광고", "대화"))),
			eq("본문"), eq(agentId));
	}

	@Test
	@DisplayName("judge_boolean은 기준 없이도 쓸 수 있다")
	void judgeBooleanWithoutCriteria() throws Exception {
		agentWith(Set.of(Permission.DECISION_EVALUATE));
		doReturn(new BooleanDecision(0.1)).when(decisions).decide(any(), anyString(), any());

		call("judge_boolean", """
			{"state":"본문","instructions":"스팸인가?"}""")
			.andExpect(jsonPath("$.result.isError").value(false));

		verify(decisions).decide(eq(new Policy<>("mcp.adhoc", new BooleanQuestion("스팸인가?"))), eq("본문"),
			eq(agentId));
	}

	@Test
	@DisplayName("judge_choice는 선택과 선택지별 확률을 돌려준다")
	void judgeChoice() throws Exception {
		agentWith(Set.of(Permission.DECISION_EVALUATE));
		doReturn(new ChoiceDecision("bug", Map.of("bug", 0.8, "feature", 0.2))).when(decisions)
			.decide(any(), anyString(), any());

		call("judge_choice", """
			{"state":"본문","instructions":"종류는?","choices":{"bug":"결함","feature":"요청"}}""")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.choice").value("bug"))
			.andExpect(jsonPath("$.result.structuredContent.probabilities.bug").value(0.8))
			.andExpect(jsonPath("$.result.structuredContent.probabilities.feature").value(0.2));

		verify(decisions).decide(
			eq(new Policy<>("mcp.adhoc", new ChoiceQuestion("종류는?", Map.of("bug", "결함", "feature", "요청")))),
			eq("본문"), eq(agentId));
	}

	@Test
	@DisplayName("judge_score는 단계를 기준으로 한 점수를 돌려준다")
	void judgeScore() throws Exception {
		agentWith(Set.of(Permission.DECISION_EVALUATE));
		doReturn(new ScoreDecision(1.4)).when(decisions).decide(any(), anyString(), any());

		call("judge_score", """
			{"state":"본문","instructions":"긴급한가?","levels":["낮음","보통","높음"]}""")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.score").value(1.4));

		verify(decisions).decide(
			eq(new Policy<>("mcp.adhoc", new ScoreQuestion("긴급한가?", List.of("낮음", "보통", "높음")))),
			eq("본문"), eq(agentId));
	}

	@Test
	@DisplayName("decision:evaluate 권한이 없으면 세 도구 모두 쓸 수 없고 판단도 호출하지 않는다")
	void rejectsWithoutPermission() throws Exception {
		agentWith(Set.of(Permission.KNOWLEDGE_READ, Permission.INGESTION_SUBMIT));

		call("judge_boolean", """
			{"state":"본문","instructions":"q"}""")
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value(containsString("Access Denied")));
		call("judge_choice", """
			{"state":"본문","instructions":"q","choices":{"a":"가","b":"나"}}""")
			.andExpect(jsonPath("$.result.isError").value(true));
		call("judge_score", """
			{"state":"본문","instructions":"q","levels":["낮음","높음"]}""")
			.andExpect(jsonPath("$.result.isError").value(true));

		verifyNoInteractions(decisions);
	}

	@Test
	@DisplayName("토큰이 없으면 인증에 실패한다")
	void rejectsWithoutToken() throws Exception {
		mvc.perform(post("/mcp")
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
				.content("""
					{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"judge_boolean","arguments":{}}}"""))
			.andExpect(status().isUnauthorized());

		verifyNoInteractions(decisions);
	}

	@Test
	@DisplayName("필수 인자가 빠지면 도구 오류이고 판단을 호출하지 않는다")
	void rejectsMissingRequiredArguments() throws Exception {
		agentWith(Set.of(Permission.DECISION_EVALUATE));

		call("judge_choice", """
			{"state":"본문","instructions":"q"}""")
			.andExpect(jsonPath("$.result.isError").value(true));
		call("judge_score", """
			{"instructions":"q","levels":["낮음","높음"]}""")
			.andExpect(jsonPath("$.result.isError").value(true));

		verifyNoInteractions(decisions);
	}

	@Test
	@DisplayName("선택지나 단계가 둘보다 적거나 질문이 비어 있으면 도구 오류이다")
	void rejectsInvalidQuestions() throws Exception {
		agentWith(Set.of(Permission.DECISION_EVALUATE));

		call("judge_choice", """
			{"state":"본문","instructions":"q","choices":{"a":"가"}}""")
			.andExpect(jsonPath("$.result.isError").value(true));
		call("judge_score", """
			{"state":"본문","instructions":"q","levels":["하나"]}""")
			.andExpect(jsonPath("$.result.isError").value(true));
		call("judge_boolean", """
			{"state":"본문","instructions":" "}""")
			.andExpect(jsonPath("$.result.isError").value(true));
		call("judge_boolean", """
			{"state":" ","instructions":"q"}""")
			.andExpect(jsonPath("$.result.isError").value(true));
		call("judge_boolean", """
			{"state":"본문","instructions":"q","trueCriteria":" "}""")
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("판단을 얻지 못하면 도구 오류이고 원인 메시지만 전달한다")
	void decisionUnavailable() throws Exception {
		agentWith(Set.of(Permission.DECISION_EVALUATE));
		doThrow(new DecisionUnavailableException("Jev 호출에 실패했다", new RuntimeException("응답 본문 secret")))
			.when(decisions).decide(any(), anyString(), any());

		call("judge_boolean", """
			{"state":"본문","instructions":"q"}""")
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value("Jev 호출에 실패했다"));

		doThrow(new DecisionUnavailableException("Jev API 키가 설정되지 않았다", null))
			.when(decisions).decide(any(), anyString(), any());
		call("judge_boolean", """
			{"state":"본문","instructions":"q"}""")
			.andExpect(jsonPath("$.result.isError").value(true))
			.andExpect(jsonPath("$.result.content[0].text").value("Jev API 키가 설정되지 않았다"));
	}
}
