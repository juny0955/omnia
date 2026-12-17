package dev.junyoung.omnia.llm.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;

import com.sun.net.httpserver.HttpServer;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.crypto.SecretCipher;
import dev.junyoung.omnia.llm.ApiType;
import dev.junyoung.omnia.llm.internal.adapter.ChatModelFactory;
import dev.junyoung.omnia.llm.internal.cache.ModelClientCache;
import dev.junyoung.omnia.llm.internal.repository.ModelRepository;
import dev.junyoung.omnia.llm.internal.repository.ProviderRepository;
import dev.junyoung.omnia.llm.administration.command.RegisterProviderCommand;
import dev.junyoung.omnia.llm.internal.repository.ModelRepository.ClientSource;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@DisplayName("마스터 키 없는 LLM 호출")
class LlmModelsWithoutMasterKeyTests {

	@Autowired
	ChatModelFactory factory;

	@Test
	@DisplayName("마스터 키 없이 키 없는 프로바이더를 등록한다")
	void registersWithoutMasterKey() {
		var providers = mock(ProviderRepository.class);
		var administration = new LlmAdministrationService(providers, mock(ModelRepository.class),
			new SecretCipher(""), new ModelClientCache());

		UUID id = administration.registerProvider(new RegisterProviderCommand("local", ApiType.OPENAI_COMPATIBLE, null, " "));

		verify(providers).insert(eq(id), eq("local"), eq(ApiType.OPENAI_COMPATIBLE), isNull(), isNull());
	}

	@Test
	@DisplayName("API 키가 없는 모델은 마스터 키 없이 호출한다")
	void callsWithoutMasterKey() throws Exception {
		var authorization = new AtomicReference<String>();
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
			byte[] response = """
				{"id":"c1","object":"chat.completion","created":1,"model":"m",
				 "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"응답"}}]}
				""".getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, response.length);
			exchange.getResponseBody().write(response);
			exchange.close();
		});
		server.start();
		try {
			UUID modelId = UUID.randomUUID();
			var repository = mock(ModelRepository.class);
			when(repository.findClientSource(modelId)).thenReturn(Optional.of(new ClientSource(modelId, UUID.randomUUID(),
				"m", true, ApiType.OPENAI_COMPATIBLE, "http://127.0.0.1:" + server.getAddress().getPort(), null)));
			var models = new LlmModelsService(repository, new SecretCipher(""), factory, new ModelClientCache());

			assertThat(models.chatClient(modelId).prompt().user("안녕").call().content()).isEqualTo("응답");
			assertThat(authorization.get()).isNull();
		} finally {
			server.stop(0);
		}
	}
}
