package dev.junyoung.omnia;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DisplayName("기본 자산 마이그레이션")
class DefaultAssetsMigrationTests {
	@Test
	@DisplayName("기존 지침을 보존하고 기존 머신에 접근을 허용한다")
	void preservesExistingAsset() throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
				.locations("classpath:db/migration").target("20261216.06").load().migrate();
			try (var connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
				var statement = connection.createStatement()) {
				statement.execute("INSERT INTO agent.machine(name) VALUES ('existing')");
				statement.execute("INSERT INTO registry.asset(type, target, name) VALUES ('INSTRUCTION', 'COMMON', 'omnia')");
				statement.execute("INSERT INTO registry.asset_version(asset_id, version) SELECT id, 1 FROM registry.asset WHERE name = 'omnia'");
				statement.execute("INSERT INTO registry.asset_file SELECT id, 1, 'INSTRUCTION.md', 'original' FROM registry.asset WHERE name = 'omnia'");
				Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
					.locations("classpath:db/migration").load().migrate();
				try (var result = statement.executeQuery("SELECT a.is_default, f.content, (SELECT count(*) FROM registry.asset_access WHERE asset_id = a.id) FROM registry.asset a JOIN registry.asset_file f ON f.asset_id = a.id WHERE a.name = 'omnia'")) {
					assertThat(result.next()).isTrue();
					assertThat(result.getBoolean(1)).isTrue();
					assertThat(result.getString(2)).isEqualTo("original");
					assertThat(result.getInt(3)).isEqualTo(1);
				}
			}
		}
	}
}
