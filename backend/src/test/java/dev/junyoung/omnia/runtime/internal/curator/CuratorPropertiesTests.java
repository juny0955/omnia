package dev.junyoung.omnia.runtime.internal.curator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

@DisplayName("큐레이터 운영 설정")
class CuratorPropertiesTests {

	@Configuration
	@EnableConfigurationProperties(CuratorProperties.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

	@Test
	@DisplayName("설정이 없으면 기본값을 쓴다")
	void defaults() {
		runner.run(context -> {
			CuratorProperties properties = context.getBean(CuratorProperties.class);
			assertThat(properties.maxConsecutiveFailures()).isEqualTo(3);
			assertThat(properties.maxChanges()).isEqualTo(20);
			assertThat(properties.toolLimits()).isEqualTo(new ToolLimits(20, 20, 20_000, 50, 200));
		});
	}

	@Test
	@DisplayName("application 설정으로 값을 바꿀 수 있다")
	void bindsConfiguredValues() {
		runner.withPropertyValues("omnia.runtime.curator.max-consecutive-failures=5",
			"omnia.runtime.curator.max-changes=8", "omnia.runtime.curator.tools.max-calls=7",
			"omnia.runtime.curator.tools.max-body-chars=1000").run(context -> {
				CuratorProperties properties = context.getBean(CuratorProperties.class);
				assertThat(properties.maxConsecutiveFailures()).isEqualTo(5);
				assertThat(properties.maxChanges()).isEqualTo(8);
				assertThat(properties.toolLimits()).isEqualTo(new ToolLimits(7, 20, 1000, 50, 200));
			});
	}

	@Test
	@DisplayName("0 이하의 값은 거부한다")
	void rejectsNonPositive() {
		runner.withPropertyValues("omnia.runtime.curator.max-changes=0")
			.run(context -> assertThat(context).hasFailed());
		assertThatThrownBy(() -> new CuratorProperties(-1, null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CuratorProperties.Tools(null, 0, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
