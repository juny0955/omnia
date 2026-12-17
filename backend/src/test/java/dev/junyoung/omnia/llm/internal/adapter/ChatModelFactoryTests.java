package dev.junyoung.omnia.llm.internal.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;

import com.sun.net.httpserver.HttpServer;

import dev.junyoung.omnia.llm.ApiType;
import dev.junyoung.omnia.llm.internal.service.LlmSettingsService;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("ChatModel 어댑터")
class ChatModelFactoryTests {

	private static final String COMPLETION = """
		{"id":"c1","object":"chat.completion","created":1,"model":"deepseek-test",
		 "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"안녕하세요"}}],
		 "usage":{"prompt_tokens":11,"completion_tokens":7,"total_tokens":18}}
		""";

	private final AtomicReference<String> path = new AtomicReference<>();
	private final AtomicReference<String> authorization = new AtomicReference<>();
	private final AtomicReference<String> body = new AtomicReference<>();
	private HttpServer server;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			path.set(exchange.getRequestURI().getPath());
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
	void stopServer() {
		server.stop(0);
	}

	private OpenAiCompatibleAdapter adapter(java.time.Duration timeout, int retries) {
		var settings = mock(LlmSettingsService.class);
		when(settings.clientSettings()).thenReturn(new LlmSettingsService.ClientSettings(timeout, retries));
		return new OpenAiCompatibleAdapter(settings);
	}

	private ChatModelFactory factory() {
		return new ChatModelFactory(List.of(adapter(java.time.Duration.ofSeconds(120), 1)));
	}

	private String baseUrl() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	@Test
	@DisplayName("OpenAI 호환 모델은 지정한 주소·키·모델로 호출하고 응답과 토큰 사용량을 돌려준다")
	void callsConfiguredEndpoint() {
		ChatModel model = factory().create(ApiType.OPENAI_COMPATIBLE,
			new AdapterConfig(baseUrl(), "sk-test-key", "deepseek-test"));

		ChatResponse response = model.call(new Prompt("안녕"));

		assertThat(path.get()).isEqualTo("/chat/completions");
		assertThat(authorization.get()).isEqualTo("Bearer sk-test-key");
		assertThat(body.get()).contains("\"model\":\"deepseek-test\"");
		assertThat(response.getResult().getOutput().getText()).isEqualTo("안녕하세요");
		assertThat(response.getMetadata().getUsage().getPromptTokens()).isEqualTo(11);
		assertThat(response.getMetadata().getUsage().getCompletionTokens()).isEqualTo(7);
	}

	@Test
	@DisplayName("키가 없으면 인증 헤더 없이 호출한다")
	void callsWithoutAuthorization() {
		ChatModel model = factory().create(ApiType.OPENAI_COMPATIBLE, new AdapterConfig(baseUrl(), null, "m"));

		assertThat(model.call(new Prompt("안녕")).getResult().getOutput().getText()).isEqualTo("안녕하세요");
		assertThat(authorization.get()).isNull();
	}

	@Test
	@DisplayName("주소가 없어도 모델을 만들 수 있다")
	void createsWithoutBaseUrl() {
		ChatModel model = factory().create(ApiType.OPENAI_COMPATIBLE, new AdapterConfig(null, "sk-test-key", "m"));

		assertThat(model).isNotNull();
	}

	@Test
	@DisplayName("어댑터가 없는 API 방식은 거부한다")
	void unknownApiType() {
		ChatModelFactory empty = new ChatModelFactory(List.of());

		assertThatThrownBy(() -> empty.create(ApiType.OPENAI_COMPATIBLE, new AdapterConfig(null, "k", "m")))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("같은 API 방식의 어댑터가 둘이면 생성 시 거부한다")
	void duplicateAdapters() {
		var adapters = List.<ChatModelAdapter>of(adapter(java.time.Duration.ofSeconds(120), 1),
			adapter(java.time.Duration.ofSeconds(120), 1));

		assertThatThrownBy(() -> new ChatModelFactory(adapters)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("연결 정보의 문자열 표현에는 API 키가 들어 있지 않다")
	void configToStringHidesKey() {
		assertThat(new AdapterConfig("http://x", "sk-very-secret", "m").toString()).doesNotContain("sk-very-secret");
	}

	@Test
	@DisplayName("새 모델을 만들 때 현재 시간 제한과 재시도 설정을 쓴다")
	void usesCurrentSettingsForNewModels() {
		var settings = mock(LlmSettingsService.class);
		when(settings.clientSettings()).thenReturn(
			new LlmSettingsService.ClientSettings(java.time.Duration.ofSeconds(30), 1),
			new LlmSettingsService.ClientSettings(java.time.Duration.ofSeconds(90), 0));
		var factory = new ChatModelFactory(List.of(new OpenAiCompatibleAdapter(settings)));
		var config = new AdapterConfig(null, "k", "m");
		var first = (OpenAiChatModel) factory.create(ApiType.OPENAI_COMPATIBLE, config);
		var second = (OpenAiChatModel) factory.create(ApiType.OPENAI_COMPATIBLE, config);
		assertThat(first.getOptions().getTimeout()).isEqualTo(java.time.Duration.ofSeconds(30));
		assertThat(first.getOptions().getMaxRetries()).isEqualTo(1);
		assertThat(second.getOptions().getTimeout()).isEqualTo(java.time.Duration.ofSeconds(90));
		assertThat(second.getOptions().getMaxRetries()).isZero();
	}

	@Test
	@DisplayName("설정한 제한 시간을 넘기면 재시도 없이 호출이 끊긴다")
	void appliesConfiguredTimeout() throws IOException {
		HttpServer slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		slow.createContext("/", exchange -> {
			try {
				Thread.sleep(3_000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			exchange.close();
		});
		slow.start();
		try {
			var adapter = adapter(java.time.Duration.ofMillis(300), 0);
			ChatModel model = new ChatModelFactory(List.of(adapter)).create(ApiType.OPENAI_COMPATIBLE,
				new AdapterConfig("http://127.0.0.1:" + slow.getAddress().getPort(), "k", "m"));
			long started = System.nanoTime();

			assertThatThrownBy(() -> model.call(new Prompt("안녕"))).isInstanceOf(RuntimeException.class);

			assertThat(java.time.Duration.ofNanos(System.nanoTime() - started)).isLessThan(java.time.Duration.ofSeconds(2));
		} finally {
			slow.stop(0);
		}
	}
}
