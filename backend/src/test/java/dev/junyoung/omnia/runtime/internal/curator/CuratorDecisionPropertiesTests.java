package dev.junyoung.omnia.runtime.internal.curator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

@DisplayName("큐레이터 판단 설정")
class CuratorDecisionPropertiesTests {

	@Configuration
	@EnableConfigurationProperties(CuratorDecisionProperties.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

	@Test
	@DisplayName("설정이 없으면 켜져 있고 임계값은 0.3이다")
	void defaults() {
		runner.run(context -> {
			CuratorDecisionProperties properties = context.getBean(CuratorDecisionProperties.class);
			assertThat(properties.enabled()).isTrue();
			assertThat(properties.rejectBelow()).isEqualTo(0.3);
		});
	}

	@Test
	@DisplayName("application 설정으로 끄거나 임계값을 바꿀 수 있다")
	void bindsConfiguredValues() {
		runner.withPropertyValues("omnia.runtime.curator.decision.enabled=false",
			"omnia.runtime.curator.decision.reject-below=0.15").run(context -> {
				CuratorDecisionProperties properties = context.getBean(CuratorDecisionProperties.class);
				assertThat(properties.enabled()).isFalse();
				assertThat(properties.rejectBelow()).isEqualTo(0.15);
			});
	}

	@Test
	@DisplayName("임계값은 0 이상 1 미만이어야 한다")
	void rejectsOutOfRangeThreshold() {
		assertThat(new CuratorDecisionProperties(null, 0.0).rejectBelow()).isZero();
		assertThatThrownBy(() -> new CuratorDecisionProperties(null, -0.1)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CuratorDecisionProperties(null, 1.0)).isInstanceOf(IllegalArgumentException.class);
	}
}
