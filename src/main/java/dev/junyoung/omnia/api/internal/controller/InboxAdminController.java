package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.InboxDetailResponse;
import dev.junyoung.omnia.api.internal.controller.dto.InboxResponse;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.query.InboxListQuery;
import dev.junyoung.omnia.ingestion.query.InboxQuery;
import dev.junyoung.omnia.ingestion.query.InboxStats;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/inbox")
@RequiredArgsConstructor
class InboxAdminController {

	private final InboxQuery inbox;

	@GetMapping
	List<InboxResponse> list(@RequestParam(required = false) String status,
		@RequestParam(required = false) Integer limit, @RequestParam(required = false) Integer offset) {
		return inbox.list(new InboxListQuery(toStatus(status), limit, offset)).stream()
			.map(InboxResponse::from).toList();
	}

	private InboxStatus toStatus(String value) {
		if (value == null) {
			return null;
		}
		try {
			return InboxStatus.valueOf(value);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("unknown inbox status: " + value);
		}
	}

	@GetMapping("/stats")
	InboxStats stats() {
		return inbox.stats();
	}

	@GetMapping("/{inboxId}")
	InboxDetailResponse get(@PathVariable UUID inboxId) {
		return InboxDetailResponse.from(inbox.get(inboxId));
	}
}
