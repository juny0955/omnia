package dev.junyoung.omnia.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 지식 그래프")
class KnowledgeGraphAdminApiTests {

	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore adminTokens;
	@Autowired JdbcClient jdbc;

	@Test
	@DisplayName("인증 없이 조회하면 401")
	void requiresAdmin() throws Exception {
		mvc.perform(get("/api/admin/knowledge/graph")).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("노드, 연결, 문서별 linkCount를 돌려준다")
	void returnsNodesLinksAndCounts() throws Exception {
		UUID a = document("A");
		UUID b = document("B");
		UUID c = document("C");
		UUID lonely = document("외톨이");
		// RELATED는 DB 제약상 from_id < to_id여야 해서 문자열(=PostgreSQL uuid) 순서로 정렬한다.
		UUID low = a.toString().compareTo(b.toString()) < 0 ? a : b;
		UUID high = low.equals(a) ? b : a;
		link(low, high, "RELATED");
		link(c, a, "PART_OF");
		jdbc.sql("INSERT INTO knowledge.tag (name) VALUES ('java')").update();
		jdbc.sql("INSERT INTO knowledge.document_tag (document_id, tag_id) SELECT ?, id FROM knowledge.tag WHERE name = 'java'")
			.param(a).update();

		mvc.perform(get("/api/admin/knowledge/graph")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminTokens.issue().token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nodes.length()").value(4))
			.andExpect(jsonPath("$.links.length()").value(2))
			.andExpect(jsonPath("$.nodes[?(@.id=='" + a + "')].linkCount").value(2))
			.andExpect(jsonPath("$.nodes[*].tags[*]").value(org.hamcrest.Matchers.contains("java")))
			.andExpect(jsonPath("$.nodes[?(@.id=='" + b + "')].linkCount").value(1))
			.andExpect(jsonPath("$.nodes[?(@.id=='" + c + "')].linkCount").value(1))
			.andExpect(jsonPath("$.nodes[?(@.id=='" + lonely + "')].linkCount").value(0))
			.andExpect(jsonPath("$.links[?(@.source=='" + low + "' && @.target=='" + high + "')].relation")
				.value("RELATED"))
			.andExpect(jsonPath("$.links[?(@.source=='" + c + "' && @.target=='" + a + "')].relation")
				.value("PART_OF"));
	}

	private UUID document(String title) {
		return jdbc.sql("INSERT INTO knowledge.document (title, summary, body) VALUES (?, 's', 'b') RETURNING id")
			.param(title).query(UUID.class).single();
	}

	private void link(UUID from, UUID to, String relation) {
		jdbc.sql("INSERT INTO knowledge.document_link (from_id, to_id, relation) VALUES (?, ?, ?)")
			.params(from, to, relation).update();
	}
}
