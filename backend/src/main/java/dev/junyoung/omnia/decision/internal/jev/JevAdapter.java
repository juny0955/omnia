package dev.junyoung.omnia.decision.internal.jev;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonProperty;

import dev.junyoung.omnia.decision.internal.settings.DecisionSettingsService;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.BooleanQuestion;
import dev.junyoung.omnia.decision.ChoiceDecision;
import dev.junyoung.omnia.decision.ChoiceQuestion;
import dev.junyoung.omnia.decision.Decision;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.decision.Question;
import dev.junyoung.omnia.decision.ScoreDecision;
import dev.junyoung.omnia.decision.ScoreQuestion;

@Component
public class JevAdapter {

	private static final String QUESTION_KEY = "q";

	private final JevProperties properties;
	private final DecisionSettingsService settings;
	private volatile ClientEntry client;

	private record ClientEntry(Duration timeout, RestClient client) { }

	public JevAdapter(JevProperties properties, DecisionSettingsService settings) {
		this.properties = properties;
		this.settings = settings;
	}

	private synchronized RestClient client(Duration timeout) {
		if (client == null || !client.timeout().equals(timeout)) {
			var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout).build());
			factory.setReadTimeout(timeout);
			client = new ClientEntry(timeout, RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(factory).build());
		}
		return client.client();
	}

	/** @throws DecisionUnavailableException 키가 없거나 호출에 실패했거나 응답이 질문과 맞지 않을 때 */
	@SuppressWarnings("unchecked")
	public <D extends Decision> JevResult<D> evaluate(Question<D> question, String state) {
		if (state == null || state.isBlank()) {
			throw new IllegalArgumentException("state must not be blank");
		}
		var current = settings.snapshot();
		if (current.apiKey() == null || current.apiKey().isBlank()) {
			throw new DecisionUnavailableException("Jev API 키가 설정되지 않았다", null);
		}
		Response response = call(client(current.timeout()), current.apiKey(), new Request(current.model(), state, Map.of(QUESTION_KEY, body(question))));
		Answer answer = response == null || response.answers() == null ? null : response.answers().get(QUESTION_KEY);
		if (answer == null) {
			throw invalid("답이 없다");
		}
		Usage usage = response.usage();
		return new JevResult<>((D) decision(question, answer), response.model(),
			usage == null ? null : usage.inputTokens(), usage == null ? null : usage.outputTokens());
	}

	private Response call(RestClient client, String apiKey, Request request) {
		try {
			return client.post()
				.uri("/v1/systemone")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.body(Response.class);
		} catch (RestClientException e) {
			throw new DecisionUnavailableException("Jev 호출에 실패했다", e);
		}
	}

	private static Map<String, Object> body(Question<?> question) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("instructions", question.instructions());
		switch (question) {
			case BooleanQuestion q -> {
				body.put("type", "noul");
				Map<String, String> criteria = new LinkedHashMap<>();
				if (q.trueCriteria() != null) {
					criteria.put("true", q.trueCriteria());
				}
				if (q.falseCriteria() != null) {
					criteria.put("false", q.falseCriteria());
				}
				if (!criteria.isEmpty()) {
					body.put("criteria", criteria);
				}
			}
			case ChoiceQuestion q -> {
				body.put("type", "choice");
				body.put("criteria", q.choices());
			}
			case ScoreQuestion q -> {
				body.put("type", "score");
				body.put("criteria", q.levels());
			}
		}
		return body;
	}

	private static Decision decision(Question<?> question, Answer answer) {
		return switch (question) {
			case BooleanQuestion q -> {
				require("noul".equals(answer.type()) && isProbability(answer.noul()), "noul 답이 아니다");
				yield new BooleanDecision(answer.noul());
			}
			case ChoiceQuestion q -> {
				require("choice".equals(answer.type()) && answer.choice() != null
					&& q.choices().containsKey(answer.choice()), "선택지에 있는 choice 답이 아니다");
				require(answer.probabilities() != null
					&& q.choices().keySet().containsAll(answer.probabilities().keySet())
					&& answer.probabilities().values().stream().allMatch(JevAdapter::isProbability), "확률이 올바르지 않다");
				yield new ChoiceDecision(answer.choice(), answer.probabilities());
			}
			case ScoreQuestion q -> {
				require("score".equals(answer.type()) && answer.score() != null
					&& answer.score() >= 0 && answer.score() <= q.levels().size() - 1, "범위 안의 score 답이 아니다");
				yield new ScoreDecision(answer.score());
			}
		};
	}

	private static boolean isProbability(Double value) {
		return value != null && value >= 0 && value <= 1;
	}

	private static void require(boolean valid, String reason) {
		if (!valid) {
			throw invalid(reason);
		}
	}

	private static DecisionUnavailableException invalid(String reason) {
		return new DecisionUnavailableException("Jev 응답이 올바르지 않다: " + reason, null);
	}

	private record Request(String model, String state, Map<String, Object> questions) {
	}

	private record Response(String model, Map<String, Answer> answers, Usage usage) {
	}

	private record Answer(String type, Double noul, String choice, Map<String, Double> probabilities, Double score) {
	}

	private record Usage(@JsonProperty("input_tokens") Integer inputTokens,
		@JsonProperty("output_tokens") Integer outputTokens) {
	}
}
