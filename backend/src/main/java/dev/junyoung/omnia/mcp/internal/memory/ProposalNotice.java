package dev.junyoung.omnia.mcp.internal.memory;

import java.util.Map;

/** project_context에 싣는 대기 건수. newCount는 이 에이전트에게 아직 안내하지 않은 제안 버전의 수이다. */
public record ProposalNotice(Map<String, Integer> pendingByType, int newCount) {
}
