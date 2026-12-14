package dev.junyoung.omnia.llm.internal.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

@DisplayName("LLM 호출 기본 설정")
class LlmClientPropertiesTests {

	@Configuration
	@EnableConfigurationProperties(LlmClientProperties.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

	@Test
	@DisplayName("설정이 없으면 120초, 재시도 1회를 쓴다")
	void defaults() {
		runner.run(context -> {
			LlmClientProperties properties = context.getBean(LlmClientProperties.class);
			assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(120));
			assertThat(properties.maxRetries()).isEqualTo(1);
		});
	}

	@Test
	@DisplayName("omnia.llm 설정으로 바꾸고 같은 접두사의 master-key는 무시한다")
	void bindsConfiguredValues() {
		runner.withPropertyValues("omnia.llm.timeout=30s", "omnia.llm.max-retries=0", "omnia.llm.master-key=abc")
			.run(context -> {
				LlmClientProperties properties = context.getBean(LlmClientProperties.class);
				assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(30));
				assertThat(properties.maxRetries()).isZero();
			});
	}

	@Test
	@DisplayName("0 이하의 제한 시간이나 음수 재시도는 거부한다")
	void rejectsInvalid() {
		assertThatThrownBy(() -> new LlmClientProperties(Duration.ZERO, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LlmClientProperties(null, -1)).isInstanceOf(IllegalArgumentException.class);
	}
}
