package dev.junyoung.omnia.llm.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;

import com.sun.net.httpserver.HttpServer;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.llm.ApiType;
import dev.junyoung.omnia.llm.administration.LlmAdministration;
import dev.junyoung.omnia.llm.administration.LlmSettingsAdministration;
import dev.junyoung.omnia.llm.administration.command.RegisterModelCommand;
import dev.junyoung.omnia.llm.administration.command.RegisterProviderCommand;
import dev.junyoung.omnia.llm.administration.command.UpdateModelCommand;
import dev.junyoung.omnia.llm.administration.command.UpdateProviderCommand;
import dev.junyoung.omnia.llm.administration.exception.ModelNotFoundException;

// 캐시 무효화는 커밋 뒤에 일어나므로 트랜잭션 없이 실행하고 만든 행은 직접 지운다.
@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@DisplayName("LLM 모델 ChatClient 조회와 캐시")
class LlmModelsTests {

	private static final String COMPLETION = """
		{"id":"c1","object":"chat.completion","created":1,"model":"m",
		 "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"응답"}}],
		 "usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}
		""";

	@Autowired
	LlmModels models;

	@Autowired
	LlmAdministration administration;

	@Autowired
	LlmSettingsAdministration settings;

	@Autowired
	JdbcClient jdbc;

	private final AtomicReference<String> authorization = new AtomicReference<>();
	private final AtomicReference<String> body = new AtomicReference<>();
	private final String suffix = UUID.randomUUID().toString().substring(0, 8);
	private HttpServer server;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
			body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			byte[] response = COMPLETION.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, response.length);
			exchange.getResponseBody().write(response);
			exchange.close();
		});
		server.start();
	}

	@AfterEach
	void cleanUp() {
		server.stop(0);
		jdbc.sql("delete from llm.model where provider_id in (select id from llm.provider where name like :p)")
			.param("p", "%-" + suffix).update();
		jdbc.sql("delete from llm.provider where name like :p").param("p", "%-" + suffix).update();
	}

	private UUID provider(String apiKey) {
		return administration.registerProvider(new RegisterProviderCommand(
			"models-" + suffix, ApiType.OPENAI_COMPATIBLE, "http://127.0.0.1:" + server.getAddress().getPort(), apiKey));
	}

	private String ask(UUID modelId) {
		return models.chatClient(modelId).prompt().user("안녕").call().content();
	}

	@Test
	@DisplayName("등록된 모델의 주소·키·식별자로 호출하고 같은 모델은 ChatClient를 재사용한다")
	void buildsAndReusesClient() {
		UUID modelId = administration.registerModel(new RegisterModelCommand(provider("sk-first"), "model-a"));

		assertThat(ask(modelId)).isEqualTo("응답");
		assertThat(authorization.get()).isEqualTo("Bearer sk-first");
		assertThat(body.get()).contains("\"model\":\"model-a\"");
		assertThat(models.chatClient(modelId)).isSameAs(models.chatClient(modelId));
	}

	@Test
	@DisplayName("호출 설정을 커밋하면 새 클라이언트를 만든다")
	void settingsChangeCreatesClient() {
		UUID modelId = administration.registerModel(new RegisterModelCommand(provider("sk-key"), "model-a"));
		ChatClient before = models.chatClient(modelId);
		try {
			settings.update(90, 0, java.util.Set.of());
			ChatClient after = models.chatClient(modelId);
			assertThat(after).isNotSameAs(before);
			assertThat(settings.get().timeoutSeconds().value()).isEqualTo(90);
			assertThat(settings.get().maxRetries().value()).isZero();
			assertThat(after.prompt().user("안녕").call().content()).isEqualTo("응답");
		} finally {
			settings.update(null, null, java.util.Set.of("timeoutSeconds", "maxRetries"));
		}
	}

	@Test
	@DisplayName("API 키를 교체하면 다음 호출부터 새 키를 쓴다")
	void replacedKeyIsUsed() {
		UUID providerId = provider("sk-old");
		UUID modelId = administration.registerModel(new RegisterModelCommand(providerId, "model-a"));
		ChatClient before = models.chatClient(modelId);
		ask(modelId);

		administration.replaceApiKey(providerId, "sk-new");

		assertThat(models.chatClient(modelId)).isNotSameAs(before);
		ask(modelId);
		assertThat(authorization.get()).isEqualTo("Bearer sk-new");
	}

	@Test
	@DisplayName("모델 식별자를 바꾸면 다음 호출부터 새 식별자를 쓴다")
	void updatedModelIsUsed() {
		UUID modelId = administration.registerModel(new RegisterModelCommand(provider("sk-key"), "model-a"));
		ask(modelId);

		administration.updateModel(new UpdateModelCommand(modelId, "model-b", true));

		ask(modelId);
		assertThat(body.get()).contains("\"model\":\"model-b\"");
	}

	@Test
	@DisplayName("provider를 바꾸면 소속 모델 모두 새 설정으로 다시 만든다")
	void providerChangeInvalidatesAllModels() {
		UUID providerId = provider("sk-key");
		UUID a = administration.registerModel(new RegisterModelCommand(providerId, "model-a"));
		UUID b = administration.registerModel(new RegisterModelCommand(providerId, "model-b"));
		ChatClient beforeA = models.chatClient(a);
		ChatClient beforeB = models.chatClient(b);

		administration.updateProvider(new UpdateProviderCommand(providerId, "models-" + suffix,
			"http://127.0.0.1:" + server.getAddress().getPort(), true));

		assertThat(models.chatClient(a)).isNotSameAs(beforeA);
		assertThat(models.chatClient(b)).isNotSameAs(beforeB);
	}

	@Test
	@DisplayName("모델이나 provider가 비활성이면 거부하고 다시 활성화하면 쓸 수 있다")
	void disabledIsRejected() {
		UUID providerId = provider("sk-key");
		UUID modelId = administration.registerModel(new RegisterModelCommand(providerId, "model-a"));
		ask(modelId);

		administration.updateModel(new UpdateModelCommand(modelId, "model-a", false));
		assertThatThrownBy(() -> models.chatClient(modelId)).isInstanceOf(ModelUnavailableException.class);

		administration.updateModel(new UpdateModelCommand(modelId, "model-a", true));
		administration.updateProvider(new UpdateProviderCommand(providerId, "models-" + suffix, null, false));
		assertThatThrownBy(() -> models.chatClient(modelId)).isInstanceOf(ModelUnavailableException.class);

		administration.updateProvider(new UpdateProviderCommand(providerId, "models-" + suffix,
			"http://127.0.0.1:" + server.getAddress().getPort(), true));
		assertThat(ask(modelId)).isEqualTo("응답");
	}

	@Test
	@DisplayName("삭제한 모델과 없는 모델은 거부한다")
	void unknownModelIsRejected() {
		UUID modelId = administration.registerModel(new RegisterModelCommand(provider("sk-key"), "model-a"));
		ask(modelId);

		administration.deleteModel(modelId);

		assertThatThrownBy(() -> models.chatClient(modelId)).isInstanceOf(ModelNotFoundException.class);
		assertThatThrownBy(() -> models.chatClient(UUID.randomUUID())).isInstanceOf(ModelNotFoundException.class);
	}

	@Test
	@DisplayName("모델 식별자를 돌려주고 비활성 모델도 조회할 수 있다")
	void returnsModelIdentifier() {
		UUID providerId = provider("sk-key");
		UUID modelId = administration.registerModel(new RegisterModelCommand(providerId, "model-id-a"));

		assertThat(models.modelIdentifier(modelId)).isEqualTo("model-id-a");

		administration.updateModel(new UpdateModelCommand(modelId, "model-id-a", false));

		assertThat(models.modelIdentifier(modelId)).isEqualTo("model-id-a");
	}

	@Test
	@DisplayName("없는 모델의 식별자 조회는 거부한다")
	void identifierOfUnknownModel() {
		assertThatThrownBy(() -> models.modelIdentifier(UUID.randomUUID())).isInstanceOf(ModelNotFoundException.class);
	}
}
