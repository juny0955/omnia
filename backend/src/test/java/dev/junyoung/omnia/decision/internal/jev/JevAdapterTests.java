package dev.junyoung.omnia.decision.internal.jev;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import dev.junyoung.omnia.decision.internal.settings.DecisionSettingsService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.sun.net.httpserver.HttpServer;

import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.BooleanQuestion;
import dev.junyoung.omnia.decision.ChoiceDecision;
import dev.junyoung.omnia.decision.ChoiceQuestion;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.decision.ScoreDecision;
import dev.junyoung.omnia.decision.ScoreQuestion;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("Jev 어댑터")
class JevAdapterTests {

	static final JsonMapper JSON = JsonMapper.builder().build();
	static final String USAGE = ",\"usage\":{\"input_tokens\":120,\"output_tokens\":12}";

	HttpServer server;
	volatile int status = 200;
	volatile String responseBody = "";
	volatile long delayMillis = 0;
	volatile String requestBody;
	volatile String authorization;
	volatile String path;
	volatile int requests = 0;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			requests++;
			path = exchange.getRequestURI().getPath();
			authorization = exchange.getRequestHeaders().getFirst("Authorization");
			requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			try {
				Thread.sleep(delayMillis);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			try {
				exchange.sendResponseHeaders(status, bytes.length);
				exchange.getResponseBody().write(bytes);
			} catch (IOException ignored) {
				// 클라이언트가 타임아웃으로 먼저 끊은 경우
			} finally {
				exchange.close();
			}
		});
		server.start();
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	private JevAdapter adapter(String apiKey, Duration timeout) {
		var properties = new JevProperties(apiKey, "http://127.0.0.1:" + server.getAddress().getPort(), null, timeout);
		var settings = mock(DecisionSettingsService.class);
		when(settings.snapshot()).thenReturn(new DecisionSettingsService.Snapshot(apiKey, properties.model(), timeout, 30, null));
		return new JevAdapter(properties, settings);
	}

	private JevAdapter adapter() {
		return adapter("test-key", Duration.ofSeconds(2));
	}

	private static String answer(String answerJson) {
		return "{\"model\":\"jev-1.14.0\",\"answers\":{\"q\":" + answerJson + "}" + USAGE + "}";
	}

	private JsonNode sent() {
		return JSON.readTree(requestBody);
	}

	@Test
	@DisplayName("변경된 스냅샷의 키와 모델을 다음 호출에 사용한다")
	void usesUpdatedSnapshot() {
		responseBody = answer("{\"type\":\"noul\",\"noul\":0.5}");
		var properties = new JevProperties("first", "http://127.0.0.1:" + server.getAddress().getPort(), null, Duration.ofSeconds(2));
		var settings = mock(DecisionSettingsService.class);
		when(settings.snapshot()).thenReturn(new DecisionSettingsService.Snapshot("first", "first-model", Duration.ofSeconds(2), 30, null),
			new DecisionSettingsService.Snapshot("second", "second-model", Duration.ofSeconds(3), 30, null));
		var adapter = new JevAdapter(properties, settings);
		adapter.evaluate(new BooleanQuestion("질문"), "본문");
		assertThat(authorization).isEqualTo("Bearer first");
		adapter.evaluate(new BooleanQuestion("질문"), "본문");
		assertThat(authorization).isEqualTo("Bearer second");
		assertThat(sent().get("model").asString()).isEqualTo("second-model");
	}

	@Test
	@DisplayName("Boolean 질문은 noul로 보내고 참일 확률을 돌려받는다")
	void booleanQuestion() {
		responseBody = answer("{\"type\":\"noul\",\"noul\":0.63}");

		JevResult<BooleanDecision> result = adapter().evaluate(new BooleanQuestion("가치가 있는가?"), "본문");

		assertThat(result.decision().probability()).isEqualTo(0.63);
		assertThat(result.model()).isEqualTo("jev-1.14.0");
		assertThat(result.inputTokens()).isEqualTo(120);
		assertThat(result.outputTokens()).isEqualTo(12);
		assertThat(path).isEqualTo("/v1/systemone");
		assertThat(authorization).isEqualTo("Bearer test-key");
		assertThat(sent().get("model").asString()).isEqualTo("jev-1.14.0");
		assertThat(sent().get("state").asString()).isEqualTo("본문");
		JsonNode question = sent().get("questions").get("q");
		assertThat(question.get("type").asString()).isEqualTo("noul");
		assertThat(question.get("instructions").asString()).isEqualTo("가치가 있는가?");
	}

	@Test
	@DisplayName("Choice 질문은 선택지를 순서대로 보내고 선택과 확률을 돌려받는다")
	void choiceQuestion() {
		responseBody = answer("{\"type\":\"choice\",\"choice\":\"noise\",\"confidence\":0.9,"
			+ "\"probabilities\":{\"knowledge\":0.05,\"noise\":0.95}}");
		Map<String, String> choices = new LinkedHashMap<>();
		choices.put("knowledge", "기술 지식");
		choices.put("noise", "잡담");

		JevResult<ChoiceDecision> result = adapter().evaluate(new ChoiceQuestion("종류는?", choices), "본문");

		assertThat(result.decision().choice()).isEqualTo("noise");
		assertThat(result.decision().probabilities()).containsEntry("noise", 0.95).containsEntry("knowledge", 0.05);
		JsonNode question = sent().get("questions").get("q");
		assertThat(question.get("type").asString()).isEqualTo("choice");
		assertThat(question.get("criteria").propertyNames()).containsExactly("knowledge", "noise");
		assertThat(question.get("criteria").get("noise").asString()).isEqualTo("잡담");
	}

	@Test
	@DisplayName("Score 질문은 단계를 배열로 보내고 점수를 돌려받는다")
	void scoreQuestion() {
		responseBody = answer("{\"type\":\"score\",\"score\":1.44,\"confidence\":0.8}");

		JevResult<ScoreDecision> result = adapter().evaluate(new ScoreQuestion("유용한가?",
			List.of("낮음", "보통", "높음")), "본문");

		assertThat(result.decision().score()).isEqualTo(1.44);
		JsonNode question = sent().get("questions").get("q");
		assertThat(question.get("type").asString()).isEqualTo("score");
		assertThat(question.get("criteria").isArray()).isTrue();
		assertThat(question.get("criteria").get(2).asString()).isEqualTo("높음");
	}

	@Test
	@DisplayName("사용량이 응답에 없으면 토큰 수는 비어 있다")
	void missingUsage() {
		responseBody = "{\"model\":\"jev-1.14.0\",\"answers\":{\"q\":{\"type\":\"noul\",\"noul\":0.5}}}";

		JevResult<BooleanDecision> result = adapter().evaluate(new BooleanQuestion("질문"), "본문");

		assertThat(result.inputTokens()).isNull();
		assertThat(result.outputTokens()).isNull();
	}

	@ParameterizedTest(name = "올바르지 않은 Boolean 응답: {0}")
	@ValueSource(strings = {
		"{\"type\":\"choice\",\"choice\":\"a\",\"probabilities\":{\"a\":1.0}}",
		"{\"type\":\"noul\",\"noul\":1.5}",
		"{\"type\":\"noul\",\"noul\":-0.1}",
		"{\"type\":\"noul\"}"})
	@DisplayName("Boolean 답이 유형이나 범위가 맞지 않으면 실패한다")
	void rejectsInvalidBooleanAnswer(String answer) {
		responseBody = answer(answer);

		assertThatThrownBy(() -> adapter().evaluate(new BooleanQuestion("질문"), "본문"))
			.isInstanceOf(DecisionUnavailableException.class).hasMessageContaining("응답이 올바르지 않다");
	}

	@ParameterizedTest(name = "올바르지 않은 Choice 응답: {0}")
	@ValueSource(strings = {
		"{\"type\":\"choice\",\"choice\":\"other\",\"probabilities\":{\"a\":0.5,\"b\":0.5}}",
		"{\"type\":\"choice\",\"choice\":\"a\",\"probabilities\":{\"a\":0.5,\"zzz\":0.5}}",
		"{\"type\":\"choice\",\"choice\":\"a\",\"probabilities\":{\"a\":1.5,\"b\":0.0}}",
		"{\"type\":\"choice\",\"choice\":\"a\"}",
		"{\"type\":\"noul\",\"noul\":0.5}"})
	@DisplayName("Choice 답이 선택지나 확률과 맞지 않으면 실패한다")
	void rejectsInvalidChoiceAnswer(String answer) {
		responseBody = answer(answer);
		ChoiceQuestion question = new ChoiceQuestion("질문", Map.of("a", "가", "b", "나"));

		assertThatThrownBy(() -> adapter().evaluate(question, "본문"))
			.isInstanceOf(DecisionUnavailableException.class).hasMessageContaining("응답이 올바르지 않다");
	}

	@ParameterizedTest(name = "범위를 벗어난 점수: {0}")
	@ValueSource(strings = {"-0.5", "2.5", "3"})
	@DisplayName("점수가 단계 범위를 벗어나면 실패한다")
	void rejectsOutOfRangeScore(String score) {
		responseBody = answer("{\"type\":\"score\",\"score\":" + score + "}");
		ScoreQuestion question = new ScoreQuestion("질문", List.of("낮음", "보통", "높음"));

		assertThatThrownBy(() -> adapter().evaluate(question, "본문"))
			.isInstanceOf(DecisionUnavailableException.class).hasMessageContaining("응답이 올바르지 않다");
	}

	@Test
	@DisplayName("답이 없는 응답은 실패한다")
	void rejectsMissingAnswer() {
		responseBody = "{\"model\":\"jev-1.14.0\",\"answers\":{}}" ;

		assertThatThrownBy(() -> adapter().evaluate(new BooleanQuestion("질문"), "본문"))
			.isInstanceOf(DecisionUnavailableException.class).hasMessageContaining("답이 없다");
	}

	@Test
	@DisplayName("HTTP 오류는 실패하며 응답 본문을 메시지에 담지 않는다")
	void httpErrorHidesBody() {
		status = 401;
		responseBody = "{\"detail\":\"본문 에코 secret-value\"}";

		assertThatThrownBy(() -> adapter().evaluate(new BooleanQuestion("질문"), "본문"))
			.isInstanceOf(DecisionUnavailableException.class)
			.hasMessage("Jev 호출에 실패했다");
	}

	@Test
	@DisplayName("서버 오류도 실패한다")
	void serverError() {
		status = 500;
		responseBody = "{}";

		assertThatThrownBy(() -> adapter().evaluate(new BooleanQuestion("질문"), "본문"))
			.isInstanceOf(DecisionUnavailableException.class);
	}

	@Test
	@DisplayName("응답이 제한 시간을 넘기면 실패한다")
	void timeout() {
		responseBody = answer("{\"type\":\"noul\",\"noul\":0.5}");
		delayMillis = 1000;

		assertThatThrownBy(() -> adapter("test-key", Duration.ofMillis(200)).evaluate(new BooleanQuestion("질문"), "본문"))
			.isInstanceOf(DecisionUnavailableException.class);
	}

	@Test
	@DisplayName("키가 없으면 호출하지 않고 실패한다")
	void missingKey() {
		assertThatThrownBy(() -> adapter(null, Duration.ofSeconds(2)).evaluate(new BooleanQuestion("질문"), "본문"))
			.isInstanceOf(DecisionUnavailableException.class).hasMessageContaining("API 키");
		assertThatThrownBy(() -> adapter("  ", Duration.ofSeconds(2)).evaluate(new BooleanQuestion("질문"), "본문"))
			.isInstanceOf(DecisionUnavailableException.class);

		assertThat(requests).isZero();
	}

	@Test
	@DisplayName("입력이 비어 있으면 호출하지 않는다")
	void blankState() {
		assertThatThrownBy(() -> adapter().evaluate(new BooleanQuestion("질문"), " "))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> adapter().evaluate(new BooleanQuestion("질문"), null))
			.isInstanceOf(IllegalArgumentException.class);

		assertThat(requests).isZero();
	}

	@Test
	@DisplayName("설정의 기본값과 로그 출력에서 키가 드러나지 않는다")
	void propertiesDefaultsAndMasking() {
		JevProperties properties = new JevProperties("super-secret", null, " ", null);

		assertThat(properties.baseUrl()).isEqualTo("https://api.typesafe.ai");
		assertThat(properties.model()).isEqualTo("jev-1.14.0");
		assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(5));
		assertThat(properties.toString()).doesNotContain("super-secret");
		assertThatThrownBy(() -> new JevProperties("k", null, null, Duration.ZERO))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("Boolean 질문의 참과 거짓 기준을 criteria로 보낸다")
	void sendsBooleanCriteria() {
		responseBody = answer("{\"type\":\"noul\",\"noul\":0.9}");

		adapter().evaluate(new BooleanQuestion("가치가 있는가?", "다시 쓸 정보", "잡담"), "본문");

		JsonNode criteria = sent().get("questions").get("q").get("criteria");
		assertThat(criteria.get("true").asString()).isEqualTo("다시 쓸 정보");
		assertThat(criteria.get("false").asString()).isEqualTo("잡담");
	}

	@Test
	@DisplayName("기준이 하나뿐이면 있는 것만 보내고 없으면 criteria를 보내지 않는다")
	void omitsMissingCriteria() {
		responseBody = answer("{\"type\":\"noul\",\"noul\":0.9}");

		adapter().evaluate(new BooleanQuestion("질문", "참 기준", null), "본문");
		JsonNode criteria = sent().get("questions").get("q").get("criteria");
		assertThat(criteria.propertyNames()).containsExactly("true");

		adapter().evaluate(new BooleanQuestion("질문"), "본문");
		assertThat(sent().get("questions").get("q").has("criteria")).isFalse();
	}
}
