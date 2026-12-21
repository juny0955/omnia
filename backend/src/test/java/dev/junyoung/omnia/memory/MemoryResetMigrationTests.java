package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DisplayName("메모리 스키마 재구성 마이그레이션")
class MemoryResetMigrationTests {

	private static final List<String> TABLES = List.of("evidence", "experience", "feedback", "memory", "proposal", "revision");

	private static Flyway flyway(PostgreSQLContainer db, String target) {
		var config = Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
			.locations("classpath:db/migration");
		return (target == null ? config : config.target(target)).load();
	}

	private static Connection connect(PostgreSQLContainer db) throws SQLException {
		return DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
	}

	private static List<String> strings(Connection c, String sql) throws SQLException {
		var values = new ArrayList<String>();
		try (var rs = c.createStatement().executeQuery(sql)) {
			while (rs.next()) {
				values.add(rs.getString(1));
			}
		}
		return values;
	}

	private static long count(Connection c, String sql) throws SQLException {
		try (var rs = c.createStatement().executeQuery(sql)) {
			rs.next();
			return rs.getLong(1);
		}
	}

	private static void assertSixEmptyTables(Connection c) throws SQLException {
		assertThat(strings(c, "SELECT table_name FROM information_schema.tables WHERE table_schema = 'memory' ORDER BY 1"))
			.containsExactlyElementsOf(TABLES);
		for (String table : TABLES) {
			assertThat(count(c, "SELECT count(*) FROM memory." + table)).as(table).isZero();
		}
	}

	@Test
	@DisplayName("빈 데이터베이스에 전체 마이그레이션하면 memory 테이블 6개만 생긴다")
	void freshInstall() throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			flyway(db, null).migrate();

			try (var c = connect(db)) {
				assertSixEmptyTables(c);
				assertThat(strings(c, "SELECT column_name FROM information_schema.columns WHERE table_schema = 'memory' AND table_name = 'proposal'"))
					.contains("action", "memory_id", "base_version", "status", "user_authored");
				assertThat(strings(c, "SELECT column_name FROM information_schema.columns WHERE table_schema = 'memory' AND table_name = 'experience'"))
					.contains("status", "reason");
				assertThat(strings(c, "SELECT column_name FROM information_schema.columns WHERE table_schema = 'memory' AND table_name = 'feedback'"))
					.containsExactlyInAnyOrder("id", "memory_id", "memory_version", "source", "created_at", "outcome", "reason", "request_key", "task_id");
			}
		}
	}

	@Test
	@DisplayName("기존 설치는 memory 데이터만 비우고 다른 스키마 데이터는 보존한다")
	void existingInstall() throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			flyway(db, "20261221.01").migrate();
			long assets;
			try (var c = connect(db); var st = c.createStatement()) {
				st.execute("INSERT INTO agent.machine(name) VALUES ('keep-me')");
				st.execute("""
					INSERT INTO memory.memory (id, title, content, scope, status, version, created_at, updated_at)
					VALUES ('00000000-0000-0000-0000-000000000001', 't', 'c', 'GLOBAL', 'ACTIVE', 1, now(), now())""");
				st.execute("""
					INSERT INTO memory.experience (id, type, context, observation, created_at)
					VALUES ('00000000-0000-0000-0000-000000000002', 'PREFERENCE', 'c', 'o', now())""");
				st.execute("""
					INSERT INTO memory.learning_experience (experience_id, dedup_key, task_key, status)
					VALUES ('00000000-0000-0000-0000-000000000002', 'k', 't', 'COUNTED')""");
				assertThat(count(c, "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'memory'")).isEqualTo(13);
				assets = count(c, "SELECT count(*) FROM registry.asset");
			}

			flyway(db, null).migrate();

			try (var c = connect(db)) {
				assertSixEmptyTables(c);
				assertThat(count(c, "SELECT count(*) FROM agent.machine WHERE name = 'keep-me'")).isEqualTo(1);
				assertThat(count(c, "SELECT count(*) FROM registry.asset")).isEqualTo(assets).isPositive();
			}
		}
	}

	@Test
	@DisplayName("기존 피드백을 보존하며 요청 키를 채운다")
	void preservesExistingFeedback() throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			flyway(db, "20261221.03").migrate();
			try (var c = connect(db); var st = c.createStatement()) {
				st.execute("INSERT INTO memory.memory (id, title, content, scope, status, version, created_at, updated_at) VALUES ('00000000-0000-0000-0000-000000000001', 't', 'c', 'GLOBAL', 'ACTIVE', 1, now(), now())");
				st.execute("INSERT INTO memory.feedback (id, memory_id, memory_version, source, outcome) VALUES ('00000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000001', 1, 'AGENT:a', 'HELPFUL')");
			}
			flyway(db, null).migrate();
			try (var c = connect(db)) {
				assertThat(strings(c, "SELECT request_key FROM memory.feedback"))
					.containsExactly("legacy:00000000-0000-0000-0000-000000000002");
			}
		}
	}

	@Test
	@DisplayName("고정한 계약을 제약조건이 지킨다")
	void contractConstraints() throws Exception {
		try (var db = new PostgreSQLContainer("postgres:18")) {
			db.start();
			flyway(db, null).migrate();
			try (var c = connect(db); var st = c.createStatement()) {
				st.execute("""
					INSERT INTO memory.memory (id, title, content, scope, status, version, created_at, updated_at)
					VALUES ('00000000-0000-0000-0000-000000000001', 't', 'c', 'GLOBAL', 'ACTIVE', 1, now(), now())""");
				assertThatThrownBy(() -> st.execute("UPDATE memory.memory SET status = 'CANDIDATE'"))
					.hasMessageContaining("memory_status_check");
				assertThatThrownBy(() -> st.execute("UPDATE memory.memory SET scope = 'TOOL', scope_key = 'x'"))
					.hasMessageContaining("memory_scope_check");
				String proposal = """
					INSERT INTO memory.proposal (id, action, memory_id, base_version, status, user_authored, title, content,
					  scope, reason, version, created_at, updated_at)
					VALUES (gen_random_uuid(), '%s', %s, %s, 'PENDING', false, 't', 'c', 'GLOBAL', '', 1, now(), now())""";
				String memory = "'00000000-0000-0000-0000-000000000001'";
				st.execute(proposal.formatted("CREATE", "NULL", "NULL"));
				assertThatThrownBy(() -> st.execute(proposal.formatted("MERGE", memory, "1")))
					.hasMessageContaining("proposal_action_check");
				assertThatThrownBy(() -> st.execute(proposal.formatted("EDIT", memory, "NULL")))
					.hasMessageContaining("proposal_check");
				st.execute(proposal.formatted("EDIT", memory, "1"));
				assertThatThrownBy(() -> st.execute(proposal.formatted("ARCHIVE", memory, "1")))
					.hasMessageContaining("uq_proposal_pending_memory");
				st.execute("INSERT INTO memory.feedback (id, memory_id, memory_version, source, outcome, request_key) VALUES (gen_random_uuid(), " + memory + ", 1, 'AGENT:a', 'HELPFUL', 'key')");
				assertThatThrownBy(() -> st.execute("INSERT INTO memory.feedback (id, memory_id, memory_version, source, outcome, request_key) VALUES (gen_random_uuid(), " + memory + ", 2, 'AGENT:a', 'GOOD', 'other')"))
					.hasMessageContaining("feedback_outcome_check");
				assertThatThrownBy(() -> st.execute("INSERT INTO memory.feedback (id, memory_id, memory_version, source, outcome, request_key) VALUES (gen_random_uuid(), " + memory + ", 1, 'AGENT:a', 'HELPFUL', 'key')"))
					.hasMessageContaining("feedback_source_request_key_key");
			}
		}
	}
}
