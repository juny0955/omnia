package dev.junyoung.omnia.knowledge.read;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("지식 검색 조건")
class KnowledgeSearchQueryTests {

	@Test
	@DisplayName("검색어와 태그가 모두 없으면 거부한다")
	void rejectsWhenQueryAndTagAreAbsent() {
		assertThatThrownBy(() -> KnowledgeSearchQuery.of("  ", null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("검색어는 공백으로 나눈 소문자 단어 목록이 된다")
	void splitsQueryIntoLowercaseTerms() {
		assertThat(KnowledgeSearchQuery.of("  Spring   Boot ", null, null).terms())
			.containsExactly("spring", "boot");
	}

	@Test
	@DisplayName("태그는 앞뒤 공백을 지우고 소문자로 바꾼다")
	void normalizesTag() {
		assertThat(KnowledgeSearchQuery.of(null, " Java ", null).tag()).isEqualTo("java");
	}

	@Test
	@DisplayName("limit은 생략하면 20이고 1~50으로 맞춘다")
	void clampsLimit() {
		assertThat(KnowledgeSearchQuery.of("a", null, null).limit()).isEqualTo(20);
		assertThat(KnowledgeSearchQuery.of("a", null, 0).limit()).isEqualTo(1);
		assertThat(KnowledgeSearchQuery.of("a", null, 999).limit()).isEqualTo(50);
	}
}
