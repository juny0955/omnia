package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.memory.feedback.FeedbackView;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/memory")
@RequiredArgsConstructor
class MemoryFeedbackAdminController {

	private final MemoryFeedback feedback;

	@GetMapping("/{id}/feedback")
	List<FeedbackView> feedback(@PathVariable UUID id) {
		return feedback.list(id);
	}
}
