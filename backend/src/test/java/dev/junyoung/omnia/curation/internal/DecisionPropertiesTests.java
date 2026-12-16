package dev.junyoung.omnia.curation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

@DisplayName("큐레이션 판단 설정")
class DecisionPropertiesTests {

	@Configuration
	@EnableConfigurationProperties(DecisionProperties.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

	@Test
	@DisplayName("설정이 없으면 켜져 있고 임계값은 0.3이다")
	void defaults() {
		runner.run(context -> {
			DecisionProperties properties = context.getBean(DecisionProperties.class);
			assertThat(properties.enabled()).isTrue();
			assertThat(properties.rejectBelow()).isEqualTo(0.3);
		});
	}

	@Test
	@DisplayName("application 설정으로 끄거나 임계값을 바꿀 수 있다")
	void bindsConfiguredValues() {
		runner.withPropertyValues("omnia.curation.decision.enabled=false",
			"omnia.curation.decision.reject-below=0.15", "omnia.curation.decision.domain-threshold=0.4",
			"omnia.curation.decision.project-threshold=0.8").run(context -> {
				DecisionProperties properties = context.getBean(DecisionProperties.class);
				assertThat(properties.enabled()).isFalse();
				assertThat(properties.rejectBelow()).isEqualTo(0.15);
				assertThat(properties.domainThreshold()).isEqualTo(0.4);
				assertThat(properties.projectThreshold()).isEqualTo(0.8);
			});
	}

	@Test
	@DisplayName("임계값은 0 이상 1 미만이어야 한다")
	void rejectsOutOfRangeThreshold() {
		assertThat(new DecisionProperties(null, 0.0).rejectBelow()).isZero();
		assertThatThrownBy(() -> new DecisionProperties(null, -0.1)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new DecisionProperties(null, 1.0)).isInstanceOf(IllegalArgumentException.class);
	}
}
