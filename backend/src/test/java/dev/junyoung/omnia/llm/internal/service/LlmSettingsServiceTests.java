package dev.junyoung.omnia.llm.internal.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.llm.internal.cache.ModelClientCache;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("LLM 설정 적용")
class LlmSettingsServiceTests {
	@Autowired LlmSettingsService settings;
	@Autowired ModelClientCache cache;
	@Autowired TransactionTemplate transactions;

	@Test
	@DisplayName("커밋하면 캐시를 지우고 롤백하면 유지한다")
	void invalidatesAfterCommitOnly() {
		UUID id = UUID.randomUUID();
		ChatClient client = org.mockito.Mockito.mock(ChatClient.class);
		transactions.executeWithoutResult(status -> {
			settings.update(70, 3, Set.of());
			cache.putIfAbsent(id, UUID.randomUUID(), client);
			assertThat(cache.get(id)).isSameAs(client);
			status.setRollbackOnly();
		});
		assertThat(cache.get(id)).isSameAs(client);
		transactions.executeWithoutResult(status -> {
			settings.update(80, 4, Set.of());
			assertThat(cache.get(id)).isSameAs(client);
		});
		assertThat(cache.get(id)).isNull();
		ChatClient replacement = org.mockito.Mockito.mock(ChatClient.class);
		ChatClient created = cache.getOrCreate(id, () -> {
			assertThat(settings.clientSettings().timeout()).isEqualTo(Duration.ofSeconds(80));
			assertThat(settings.clientSettings().maxRetries()).isEqualTo(4);
			return cache.putIfAbsent(id, UUID.randomUUID(), replacement);
		});
		assertThat(created).isSameAs(replacement);
		assertThat(settings.clientSettings().timeout()).isEqualTo(Duration.ofSeconds(80));
		assertThat(settings.clientSettings().maxRetries()).isEqualTo(4);
		transactions.executeWithoutResult(status -> settings.update(null, null, Set.of("timeoutSeconds", "maxRetries")));
		assertThat(settings.get().timeoutSeconds().source().name()).isEqualTo("DEFAULT");
		assertThat(settings.get().timeoutSeconds().value()).isEqualTo(120);
		assertThat(settings.get().maxRetries().source().name()).isEqualTo("DEFAULT");
		assertThat(settings.get().maxRetries().value()).isEqualTo(1);
	}
}
