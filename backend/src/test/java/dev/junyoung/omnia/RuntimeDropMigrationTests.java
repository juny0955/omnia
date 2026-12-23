package dev.junyoung.omnia;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DisplayName("Runtime 스키마 제거 마이그레이션")
class RuntimeDropMigrationTests {

	private static Flyway flyway(PostgreSQLContainer db, String target) {
		var config = Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
			.locations("classpath:db/migration");
		return (target == null ? config : config.target(target)).load();
	}

	private static long count(java.sql.Connection c, String sql) throws Exception {
		try (var rs = c.createStatement().executeQuery(sql)) {
			rs.next();
			return rs.getLong(1);
		}
	}

	@Test
	@DisplayName("기존 설치는 runtime 스키마만 사라지고 다른 스키마는 보존된다")
	void dropsOnlyRuntime() throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			flyway(db, "20261222.01").migrate();

			try (var c = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword())) {
				assertThat(count(c, "SELECT count(*) FROM information_schema.schemata WHERE schema_name = 'runtime'")).isEqualTo(1);
				long before = count(c, "SELECT count(*) FROM information_schema.tables WHERE table_schema <> 'runtime' AND table_schema NOT IN ('pg_catalog', 'information_schema')");

				flyway(db, null).migrate();

				assertThat(count(c, "SELECT count(*) FROM information_schema.schemata WHERE schema_name = 'runtime'")).isZero();
				assertThat(count(c, "SELECT count(*) FROM information_schema.tables WHERE table_schema <> 'runtime' AND table_schema NOT IN ('pg_catalog', 'information_schema')"))
					.isEqualTo(before);
			}
		}
	}
}
