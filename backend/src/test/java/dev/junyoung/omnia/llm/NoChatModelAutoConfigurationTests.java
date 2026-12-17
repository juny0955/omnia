package dev.junyoung.omnia.llm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;

import dev.junyoung.omnia.TestcontainersConfiguration;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@DisplayName("LLM 자동 설정")
class NoChatModelAutoConfigurationTests {

	@Autowired
	ApplicationContext context;

	@Test
	@DisplayName("ChatModel과 ChatClient.Builder 빈이 자동으로 만들어지지 않는다")
	void noAutoConfiguredModels() {
		assertThat(context.getBeanNamesForType(ChatModel.class)).isEmpty();
		assertThat(context.getBeanNamesForType(ChatClient.Builder.class)).isEmpty();
	}
}
