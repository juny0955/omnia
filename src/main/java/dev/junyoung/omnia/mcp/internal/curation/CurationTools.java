package dev.junyoung.omnia.mcp.internal.curation;

import java.util.List;
import java.util.UUID;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.CurationChange;
import dev.junyoung.omnia.curation.CurationResult;
import dev.junyoung.omnia.curation.InboxCuration;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.mcp.internal.CurrentAgent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class CurationTools {

	private final InboxCuration inboxCuration;

	@McpTool(
		name = "inbox_claim",
		description = """
			처리할 Inbox 항목 하나를 가져온다. 가장 오래된 PENDING 항목이 PROCESSING으로 바뀌고 내용이 반환된다.

			처리 흐름:
			1. inbox_claim으로 항목을 가져온다. claimed가 false이면 처리할 항목이 없으므로 종료한다.
			2. knowledge_search로 같은 주제의 문서가 이미 있는지 확인한다.
			3. inbox_complete로 지식에 반영하거나, 반영할 가치가 없으면 inbox_reject, 처리하지 못하면 inbox_fail을 호출한다.

			가져온 항목은 한 번에 하나만 처리한다. 오랫동안 처리를 끝내지 않으면 다시 처리 대상이 될 수 있다.
			attempt는 이번이 몇 번째 시도인지를 나타낸다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('curation:process')")
	public InboxClaimResult inboxClaim() {
		return inboxCuration.claim()
			.map(item -> new InboxClaimResult(true, ClaimedItem.from(item)))
			.orElseGet(() -> new InboxClaimResult(false, null));
	}

	@McpTool(
		name = "inbox_complete",
		description = """
			가져온 Inbox 항목을 지식에 반영하고 COMPLETED로 확정한다.
			changes를 순서대로 적용하며, 하나라도 실패하면 아무것도 반영되지 않고 항목은 PROCESSING으로 남는다.
			반영할 변경이 없어도(이미 있는 내용) changes를 비워 호출해 완료할 수 있다.

			변경 type:
			- CREATE: 새 문서. title, summary, body와 태그(tagIds 또는 newTagNames, 합쳐서 1개 이상)가 필요하다.
			- UPDATE: 기존 문서 수정. id와 바꿀 필드만 준다. body를 바꾸면 summary도 함께 준다.
			- LINK: 두 문서 연결. 시작 문서(fromId 또는 fromRef), 끝 문서(toId 또는 toRef), relation이 필요하다. 이미 있는 연결이면 변화가 없다.

			ref:
			- CREATE에 ref(임시 이름)를 주면 뒤쪽 LINK의 fromRef/toRef로 그 문서를 가리킬 수 있다.
			- 이미 있는 문서는 fromId/toId로 가리킨다. 한쪽 끝에는 id와 ref 중 하나만 준다.
			- ref는 이 요청 안에서만 유효하며 중복되거나 만들기 전에 가리키면 오류이다.

			문서 분할: 원본 UPDATE(줄인 body와 summary) → 새 문서 CREATE(ref 지정) → 새 문서에서 원본으로 LINK(PART_OF).

			작성 규칙:
			- 태그는 knowledge_tags로 확인해 기존 태그의 id를 tagIds로 쓰고, 맞는 태그가 없을 때만 newTagNames로 만든다.
			  newTagNames는 소문자와 하이픈으로 쓰고 범용적인 이름을 사용한다. 문서당 3~5개를 권장한다.
			- 한 문서는 하나의 주제만 다루고 본문은 20,000자 이하로 쓴다. 길면 주제별로 나눈다.
			- summary는 500자 이하이다. 검색 결과에 노출되므로 본문을 읽지 않아도 내용을 알 수 있게 쓴다.

			반환되는 applied는 요청한 변경과 같은 순서이며 operation이 CREATE, UPDATE, UNCHANGED 중 무엇인지 알려 준다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('curation:process')")
	public InboxCompleteResult inboxComplete(
		@McpToolParam(description = "inbox_claim으로 가져온 항목 id") UUID inboxId,
		@McpToolParam(
			description = "지식에 적용할 변경 목록. 순서대로 적용된다. 반영할 내용이 없으면 빈 목록.",
			required = false
		) List<ChangeInput> changes) {
		List<CurationChange> mapped = (changes == null) ? List.of() : changes.stream()
			.map(ChangeMapping::toChange)
			.toList();
		CurationResult result = inboxCuration.complete(inboxId, CurrentAgent.get().agentId(), mapped);
		return new InboxCompleteResult(inboxId, result.applied().stream().map(ChangeMapping::toResult).toList());
	}

	@McpTool(
		name = "inbox_reject",
		description = """
			가져온 Inbox 항목을 지식으로 반영하지 않기로 하고 REJECTED로 확정한다. 되돌릴 수 없다.

			사용 대상:
			- 이미 같은 내용의 문서가 있어 반영할 필요가 없는 경우
			- 보존할 가치가 없거나 내용을 판단할 수 없는 경우
			- 비밀 키 등 지식으로 두면 안 되는 정보가 들어 있는 경우

			처리 중 오류가 나서 반영하지 못한 경우에는 reject가 아니라 inbox_fail을 쓴다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('curation:process')")
	public InboxProcessedResult inboxReject(
		@McpToolParam(description = "inbox_claim으로 가져온 항목 id") UUID inboxId,
		@McpToolParam(description = "반영하지 않는 이유. 비워 둘 수 없다.") String reason) {
		inboxCuration.reject(inboxId, CurrentAgent.get().agentId(), reason);
		return new InboxProcessedResult(inboxId, InboxStatus.REJECTED);
	}

	@McpTool(
		name = "inbox_fail",
		description = """
			가져온 Inbox 항목의 처리에 실패했음을 기록한다.
			시도 횟수가 남아 있으면 항목이 PENDING으로 돌아가 나중에 다시 처리되고, 3회를 소진하면 FAILED로 확정된다.
			반환된 status로 재시도 여부를 알 수 있다.

			항목 내용 자체가 문제라면 inbox_reject를 쓴다. 일시적인 오류나 처리하지 못한 경우에 쓴다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('curation:process')")
	public InboxProcessedResult inboxFail(
		@McpToolParam(description = "inbox_claim으로 가져온 항목 id") UUID inboxId,
		@McpToolParam(description = "실패 원인. 비워 둘 수 없다.") String errorMessage) {
		InboxStatus status = inboxCuration.fail(inboxId, CurrentAgent.get().agentId(), errorMessage);
		return new InboxProcessedResult(inboxId, status);
	}
}
