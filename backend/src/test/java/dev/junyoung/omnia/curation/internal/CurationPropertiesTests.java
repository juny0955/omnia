package dev.junyoung.omnia.curation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import dev.junyoung.omnia.curation.internal.executor.ToolLimits;

@DisplayName("큐레이션 운영 설정")
class CurationPropertiesTests {

	@Configuration
	@EnableConfigurationProperties(CurationProperties.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

	@Test
	@DisplayName("설정이 없으면 기본값을 쓴다")
	void defaults() {
		runner.run(context -> {
			CurationProperties properties = context.getBean(CurationProperties.class);
			assertThat(properties.maxConsecutiveFailures()).isEqualTo(3);
			assertThat(properties.maxChanges()).isEqualTo(20);
			assertThat(properties.toolLimits()).isEqualTo(new ToolLimits(20, 20, 20_000, 50, 200));
		});
	}

	@Test
	@DisplayName("application 설정으로 값을 바꿀 수 있다")
	void bindsConfiguredValues() {
		runner.withPropertyValues("omnia.curation.max-consecutive-failures=5",
			"omnia.curation.max-changes=8", "omnia.curation.tools.max-calls=7",
			"omnia.curation.tools.max-body-chars=1000").run(context -> {
				CurationProperties properties = context.getBean(CurationProperties.class);
				assertThat(properties.maxConsecutiveFailures()).isEqualTo(5);
				assertThat(properties.maxChanges()).isEqualTo(8);
				assertThat(properties.toolLimits()).isEqualTo(new ToolLimits(7, 20, 1000, 50, 200));
			});
	}

	@Test
	@DisplayName("0 이하의 값은 거부한다")
	void rejectsNonPositive() {
		runner.withPropertyValues("omnia.curation.max-changes=0")
			.run(context -> assertThat(context).hasFailed());
		assertThatThrownBy(() -> new CurationProperties(-1, null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CurationProperties.Tools(null, 0, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
