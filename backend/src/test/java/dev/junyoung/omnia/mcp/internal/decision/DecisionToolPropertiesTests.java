package dev.junyoung.omnia.mcp.internal.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

@DisplayName("판단 도구 설정")
class DecisionToolPropertiesTests {

	@Configuration
	@EnableConfigurationProperties(DecisionToolProperties.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

	@Test
	@DisplayName("설정이 없으면 기본값을 쓴다")
	void defaults() {
		runner.run(context -> {
			DecisionToolProperties properties = context.getBean(DecisionToolProperties.class);
			assertThat(properties.callsPerMinute()).isEqualTo(30);
			assertThat(properties.maxStateChars()).isEqualTo(20_000);
			assertThat(properties.maxTextChars()).isEqualTo(2_000);
			assertThat(properties.maxOptions()).isEqualTo(20);
		});
	}

	@Test
	@DisplayName("application 설정으로 값을 바꿀 수 있다")
	void bindsConfiguredValues() {
		runner.withPropertyValues("omnia.mcp.decision.calls-per-minute=5", "omnia.mcp.decision.max-state-chars=100",
			"omnia.mcp.decision.max-text-chars=50", "omnia.mcp.decision.max-options=4").run(context -> {
				DecisionToolProperties properties = context.getBean(DecisionToolProperties.class);
				assertThat(properties).isEqualTo(new DecisionToolProperties(5, 100, 50, 4));
			});
	}

	@Test
	@DisplayName("0 이하의 값은 거부한다")
	void rejectsNonPositiveValues() {
		assertThatThrownBy(() -> new DecisionToolProperties(0, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new DecisionToolProperties(null, -1, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new DecisionToolProperties(null, null, 0, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new DecisionToolProperties(null, null, null, 0))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
