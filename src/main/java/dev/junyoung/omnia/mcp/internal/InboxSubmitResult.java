package dev.junyoung.omnia.mcp.internal;

import java.util.UUID;

/** inbox_submit 도구의 출력. 에이전트는 id로 나중에 상태를 조회한다. */
public record InboxSubmitResult(UUID id, String status) {
}
