package dev.junyoung.omnia.mcp.internal.memory;

/** 의사 확인 결과. 저장하지 않으며, 최종 확정은 관리자가 reviewUrl에서 한다. */
public record ProposalIntentResult(ProposalResult proposal, String intent, boolean finalized, String reviewUrl) {
}
