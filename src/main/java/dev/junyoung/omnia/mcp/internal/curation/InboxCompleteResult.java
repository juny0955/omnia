package dev.junyoung.omnia.mcp.internal.curation;

import java.util.List;
import java.util.UUID;

/** inbox_complete 도구의 출력. applied는 요청한 변경과 같은 순서이다. */
public record InboxCompleteResult(UUID inboxId, List<AppliedChangeResult> applied) {
}
