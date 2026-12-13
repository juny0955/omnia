package dev.junyoung.omnia;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	public static final String ADMIN_PASSWORD = "test-admin-password";

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgres() {
		return new PostgreSQLContainer("postgres:18");
	}

	@Bean
	DynamicPropertyRegistrar llmMasterKey() {
		String key = java.util.Base64.getEncoder().encodeToString(new byte[32]);
		return registry -> registry.add("omnia.llm.master-key", () -> key);
	}

	@Bean
	DynamicPropertyRegistrar runtimeSchedulerPollInterval() {
		return registry -> registry.add("omnia.runtime.scheduler.poll-interval", () -> "PT24H");
	}

	@Bean
	DynamicPropertyRegistrar adminPasswordHash() {
		String hash = new BCryptPasswordEncoder(4).encode(ADMIN_PASSWORD);
		return registry -> registry.add("omnia.admin.password-hash", () -> hash);
	}
}
