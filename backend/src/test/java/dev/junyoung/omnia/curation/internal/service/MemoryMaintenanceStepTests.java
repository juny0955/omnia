package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.curation.internal.maintenance.ChatMaintenanceLlm;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.ProposalService;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("기억 유지보수 분석")
class MemoryMaintenanceStepTests {
	@Autowired MemoryMaintenanceStep step;
	@Autowired MemoryService memories;
	@Autowired ProposalService proposals;
	@Autowired JdbcClient jdbc;
	@MockitoBean ChatMaintenanceLlm llm;

	private UUID memory() {
		return proposals.proposeAndApprove(new MemoryDraft("규칙", "기존 내용", "GLOBAL", null), List.of()).memoryId();
	}

	private void feedback(UUID id, String outcome) {
		UUID feedbackId = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO memory.feedback (id, memory_id, memory_version, source, outcome, reason, request_key)
			VALUES (?, ?, 1, 'test', ?, '근거', ?)
			""").params(feedbackId, id, outcome, feedbackId.toString()).update();
	}

	@Test
	@DisplayName("부정 피드백으로 승인 대기 제안만 만들고 중복 제안을 생략한다")
	void createsOnlyProposal() throws Exception {
		UUID id = memory();
		feedback(id, "INCORRECT");
		when(llm.decide(any(), any(), any())).thenReturn(new ChatMaintenanceLlm.Decision("EDIT", "오류 수정", "수정", "새 내용"));
		assertThat(step.run(UUID.randomUUID(), Duration.ofSeconds(10))).isEqualTo(new MemoryMaintenanceStep.Result(1, 1));
		assertThat(proposals.pending()).singleElement().satisfies(p -> {
			assertThat(p.action()).isEqualTo("EDIT");
			assertThat(p.memoryId()).isEqualTo(id);
		});
		assertThat(memories.list()).filteredOn(m -> m.id().equals(id)).singleElement()
			.satisfies(m -> assertThat(m.content()).isEqualTo("기존 내용"));
		feedback(id, "CORRECTED");
		assertThat(step.run(UUID.randomUUID(), Duration.ofSeconds(10))).isEqualTo(new MemoryMaintenanceStep.Result(0, 0));
		verify(llm, times(1)).decide(any(), any(), any());
	}

	@Test
	@DisplayName("새 피드백이 들어올 때만 같은 기억을 다시 분석한다")
	void reanalyzesOnlyWithNewFeedback() throws Exception {
		UUID id = memory();
		feedback(id, "OUTDATED");
		when(llm.decide(any(), any(), any())).thenReturn(new ChatMaintenanceLlm.Decision("NONE", "변경 없음", null, null));
		step.run(UUID.randomUUID(), Duration.ofSeconds(10));
		step.run(UUID.randomUUID(), Duration.ofSeconds(10));
		verify(llm, times(1)).decide(any(), any(), any());
		feedback(id, "HELPFUL");
		step.run(UUID.randomUUID(), Duration.ofSeconds(10));
		verify(llm, times(2)).decide(any(), any(), any());
	}
}
