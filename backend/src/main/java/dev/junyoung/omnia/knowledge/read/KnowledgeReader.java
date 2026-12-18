package dev.junyoung.omnia.knowledge.read;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KnowledgeReader {

	/**
	 * 단어별 부분 일치로 문서를 검색한다. 모든 단어가 제목·요약·본문 중 어딘가에 있어야 하며,
	 * 제목 3·요약 2·본문 1점의 합이 높은 순, 같으면 최근 수정순으로 정렬한다.
	 * 본문은 포함하지 않는다.
	 */
	List<DocumentSummary> search(KnowledgeSearchQuery query);

	/** 검색어가 없으면 최근 수정순, 있으면 search와 같은 관련도순이다. */
	List<DocumentListItem> list(DocumentListQuery query);

	/** 문서 하나를 본문과 링크까지 읽는다. 없으면 비어 있다. */
	Optional<DocumentDetail> get(UUID id);

	KnowledgeStats stats();

	/** 태그와 태그별 문서 수를 이름순으로 돌려준다. */
	List<TagCount> listTags();

	/** 문서 전체와 링크 전체를 한 번에 읽는다. */
	KnowledgeGraph graph();
}
