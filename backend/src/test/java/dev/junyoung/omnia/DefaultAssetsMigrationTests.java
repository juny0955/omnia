package dev.junyoung.omnia;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.nio.charset.StandardCharsets;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DisplayName("기본 자산 마이그레이션")
class DefaultAssetsMigrationTests {
	@Test
	@DisplayName("빈 데이터베이스에 기본 지침과 정확한 본문이 등록된다")
	void createsDefaultInstruction() throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
				.locations("classpath:db/migration").load().migrate();
			String expected;
			try (var resource = getClass().getResourceAsStream("/default-assets/INSTRUCTION.md")) {
				expected = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
			}
			try (var connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
				var statement = connection.createStatement();
				var result = statement.executeQuery("SELECT a.is_default, v.version, f.path, f.content FROM registry.asset a JOIN registry.asset_version v ON v.asset_id = a.id JOIN registry.asset_file f ON f.asset_id = v.asset_id AND f.version = v.version WHERE a.type = 'INSTRUCTION' AND a.target = 'COMMON' AND a.name = 'omnia' AND v.version = (SELECT max(version) FROM registry.asset_version WHERE asset_id = a.id)")) {
				assertThat(result.next()).isTrue();
				assertThat(result.getBoolean(1)).isTrue();
				assertThat(result.getInt(2)).isEqualTo(2);
				assertThat(result.getString(3)).isEqualTo("INSTRUCTION.md");
				assertThat(result.getString(4)).isEqualTo(expected);
				assertThat(result.next()).isFalse();
			}
			try (var connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
				var statement = connection.createStatement();
				var result = statement.executeQuery("SELECT (SELECT count(*) FROM registry.asset_version v WHERE v.asset_id = a.id), (SELECT count(*) FROM registry.asset_file f WHERE f.asset_id = a.id) FROM registry.asset a WHERE a.type = 'INSTRUCTION' AND a.target = 'COMMON' AND a.name = 'omnia'")) {
				assertThat(result.next()).isTrue();
				assertThat(result.getInt(1)).isEqualTo(2);
				assertThat(result.getInt(2)).isEqualTo(2);
			}
		}
	}

	@Test
	@DisplayName("기존 머신에 새 기본 지침의 접근이 허용된다")
	void grantsNewInstructionToExistingMachine() throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
				.locations("classpath:db/migration").target("20261216.06").load().migrate();
			try (var connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
				var statement = connection.createStatement()) {
				statement.execute("INSERT INTO agent.machine(name) VALUES ('existing')");
				Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
					.locations("classpath:db/migration").load().migrate();
				try (var result = statement.executeQuery("SELECT count(*) FROM registry.asset_access x JOIN agent.machine m ON m.id = x.machine_id JOIN registry.asset a ON a.id = x.asset_id WHERE m.name = 'existing' AND a.type = 'INSTRUCTION' AND a.target = 'COMMON' AND a.name = 'omnia'")) {
					assertThat(result.next()).isTrue();
					assertThat(result.getInt(1)).isEqualTo(1);
				}
			}
		}
	}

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

	@ParameterizedTest
	@ValueSource(strings = {"unchanged", "edited", "extraFile", "laterOriginal"})
	@DisplayName("최신 지침이 원본 그대로인 경우에만 새 버전을 발행한다")
	void upgradesOnlyUnchangedInstruction(String scenario) throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
				.locations("classpath:db/migration").target("20261218.03").load().migrate();
			try (var connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
				var statement = connection.createStatement()) {
				statement.execute("INSERT INTO agent.machine(name) VALUES ('existing')");
				statement.execute("INSERT INTO registry.asset_access(machine_id, asset_id) SELECT m.id, a.id FROM agent.machine m CROSS JOIN registry.asset a WHERE m.name = 'existing' AND a.name = 'omnia'");
				statement.execute("UPDATE registry.asset SET updated_at = '2000-01-01', created_at = '2000-01-01' WHERE name = 'omnia'");
				if (scenario.equals("edited")) {
					statement.execute("UPDATE registry.asset_file SET content = 'edited' WHERE asset_id = (SELECT id FROM registry.asset WHERE name = 'omnia')");
				} else if (scenario.equals("extraFile")) {
					statement.execute("INSERT INTO registry.asset_file SELECT id, 1, 'extra.md', 'extra' FROM registry.asset WHERE name = 'omnia'");
				} else if (scenario.equals("laterOriginal")) {
					statement.execute("INSERT INTO registry.asset_version SELECT id, 2, now() FROM registry.asset WHERE name = 'omnia'");
					statement.execute("INSERT INTO registry.asset_file SELECT asset_id, 2, path, content FROM registry.asset_file WHERE version = 1 AND asset_id = (SELECT id FROM registry.asset WHERE name = 'omnia')");
				}
				String previousContent;
				try (var previous = statement.executeQuery("SELECT content FROM registry.asset_file WHERE asset_id = (SELECT id FROM registry.asset WHERE name = 'omnia') AND version = 1 AND path = 'INSTRUCTION.md'")) {
					assertThat(previous.next()).isTrue();
					previousContent = previous.getString(1);
				}
				Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
					.locations("classpath:db/migration").load().migrate();
				try (var previous = statement.executeQuery("SELECT content FROM registry.asset_file WHERE asset_id = (SELECT id FROM registry.asset WHERE name = 'omnia') AND version = 1 AND path = 'INSTRUCTION.md'")) {
					assertThat(previous.next()).isTrue();
					assertThat(previous.getString(1)).isEqualTo(previousContent);
				}
				try (var result = statement.executeQuery("SELECT v.version, f.content, a.updated_at > '2000-01-01'::timestamptz, (SELECT count(*) FROM registry.asset_access WHERE asset_id = a.id), (SELECT count(*) FROM registry.asset_version WHERE asset_id = a.id), (SELECT count(*) FROM registry.asset_file WHERE asset_id = a.id AND version = v.version) FROM registry.asset a JOIN registry.asset_version v ON v.asset_id = a.id JOIN registry.asset_file f ON f.asset_id = v.asset_id AND f.version = v.version AND f.path = 'INSTRUCTION.md' WHERE a.name = 'omnia' AND v.version = (SELECT max(version) FROM registry.asset_version WHERE asset_id = a.id)")) {
					assertThat(result.next()).isTrue();
					boolean upgraded = scenario.equals("unchanged") || scenario.equals("laterOriginal");
					assertThat(result.getInt(1)).isEqualTo(scenario.equals("laterOriginal") ? 3 : upgraded ? 2 : 1);
					if (upgraded) {
						try (var resource = getClass().getResourceAsStream("/default-assets/INSTRUCTION.md")) {
							assertThat(result.getString(2)).isEqualTo(new String(resource.readAllBytes(), StandardCharsets.UTF_8));
						}
					} else if (scenario.equals("edited")) {
						assertThat(result.getString(2)).isEqualTo("edited");
					}
					assertThat(result.getBoolean(3)).isEqualTo(upgraded);
					assertThat(result.getInt(4)).isEqualTo(1);
					assertThat(result.getInt(5)).isEqualTo(scenario.equals("laterOriginal") ? 3 : upgraded ? 2 : 1);
					assertThat(result.getInt(6)).isEqualTo(scenario.equals("extraFile") ? 2 : 1);
				}
			}
		}
	}
}
