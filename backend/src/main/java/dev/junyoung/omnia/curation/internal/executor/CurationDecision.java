package dev.junyoung.omnia.curation.internal.executor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.knowledge.LinkRelation;

/**
 * LLM이 Inbox 항목 하나에 대해 내리는 결정. 구조화 출력의 대상이며, 반영은 {@link DecisionValidator}가
 * 검증해 변환한 뒤 Java가 한다.
 *
 * @param action COMPLETE는 changes를 반영해 처리를 끝내고, REJECT는 reason을 남기고 반려한다
 * @param reason REJECT일 때 필수
 * @param changes COMPLETE일 때의 변경 목록. 순서대로 적용되며 비어 있어도 된다
 */
public record CurationDecision(Action action, String reason, List<Change> changes) {

	public enum Action {
		COMPLETE, REJECT
	}

	public enum ChangeType {
		CREATE, UPDATE, LINK
	}

	/**
	 * 변경 하나. type에 따라 쓰는 필드가 다르다.
	 * CREATE: ref(선택), title, summary, body, tagIds/newTagNames, metadata.
	 * UPDATE: id와 바꿀 필드(null인 필드는 그대로 둔다).
	 * LINK: from(fromId 또는 fromRef), to(toId 또는 toRef), relation. 양 끝은 id와 ref 중 하나만 준다.
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Change(ChangeType type, String ref, UUID id, String title, String summary, String body,
		List<Integer> tagIds, List<String> newTagNames, Map<String, Object> metadata, UUID fromId, String fromRef,
		UUID toId, String toRef, LinkRelation relation) {
	}
}
