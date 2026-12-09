package dev.junyoung.omnia.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("Inbox 제출")
class InboxSubmissionTests {

	@Autowired
	InboxSubmission inboxSubmission;

	@Autowired
	JdbcClient jdbc;

	private final UUID agent = UUID.randomUUID();

	@Test
	@DisplayName("제출하면 PENDING으로 저장된다")
	void savesSubmissionAsPending() {
		UUID id = inboxSubmission.submit(
			new InboxSubmitCommand("제목", "본문", "MARKDOWN", Map.of("source", "web"), agent));

		Map<String, Object> row = row(id);
		assertThat(row.get("title")).isEqualTo("제목");
		assertThat(row.get("content")).isEqualTo("본문");
		assertThat(row.get("content_type")).isEqualTo("MARKDOWN");
		assertThat(row.get("source")).isEqualTo("web");
		assertThat(row.get("submitted_by")).isEqualTo(agent);
		assertThat(row.get("status")).isEqualTo("PENDING");
		assertThat(row.get("attempt_count")).isEqualTo(0);
		assertThat(row.get("not_started")).isEqualTo(true);
		assertThat(row.get("not_processed")).isEqualTo(true);
	}

	@Test
	@DisplayName("생략한 값은 기본값으로 저장된다")
	void appliesDefaultsWhenOmitted() {
		UUID id = inboxSubmission.submit(new InboxSubmitCommand(null, "본문", null, null, agent));

		Map<String, Object> row = row(id);
		assertThat(row.get("title")).isNull();
		assertThat(row.get("content_type")).isEqualTo("TEXT");
		assertThat(row.get("metadata_empty")).isEqualTo(true);
	}

	@Test
	@DisplayName("제출마다 다른 ID를 반환한다")
	void returnsDistinctIdPerSubmission() {
		UUID first = inboxSubmission.submit(new InboxSubmitCommand("a", "본문", null, null, agent));
		UUID second = inboxSubmission.submit(new InboxSubmitCommand("a", "본문", null, null, agent));

		assertThat(first).isNotNull().isNotEqualTo(second);
	}

	private Map<String, Object> row(UUID id) {
		return jdbc.sql("""
				select title, content, content_type, submitted_by, status, attempt_count,
				       metadata ->> 'source' as source,
				       metadata = '{}'::jsonb as metadata_empty,
				       started_at is null as not_started,
				       processed_at is null as not_processed
				from ingestion.inbox where id = :id
				""")
			.param("id", id)
			.query()
			.singleRow();
	}
}
