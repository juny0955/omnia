package dev.junyoung.omnia.mcp.internal.curation;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

/** inbox_claim 도구의 출력. 처리할 항목이 없으면 claimed가 false이고 item이 빠진다. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record InboxClaimResult(boolean claimed, @Nullable ClaimedItem item) {
}
