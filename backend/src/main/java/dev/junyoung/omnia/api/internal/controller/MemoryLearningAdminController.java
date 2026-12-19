package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.memory.feedback.FeedbackCommand;
import dev.junyoung.omnia.memory.feedback.FeedbackCount;
import dev.junyoung.omnia.memory.feedback.FeedbackOutcome;
import dev.junyoung.omnia.memory.feedback.FeedbackReceipt;
import dev.junyoung.omnia.memory.feedback.FeedbackView;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;
import dev.junyoung.omnia.memory.learning.LearningFinding;
import dev.junyoung.omnia.memory.learning.LearningTrace;
import dev.junyoung.omnia.memory.learning.MemoryLearning;
import lombok.RequiredArgsConstructor;

/** 메모리 피드백과 학습 분석 결과의 관리자 API. 피드백은 관리자의 직접 평가(USER)로 기록된다. */
@RestController
@RequestMapping("/api/admin/memory")
@RequiredArgsConstructor
class MemoryLearningAdminController {

	private final MemoryFeedback feedback;
	private final MemoryLearning learning;

	record FeedbackRequest(Integer version, String outcome, String reason, UUID taskId) {
	}

	@GetMapping("/{id}/feedback")
	List<FeedbackView> feedback(@PathVariable UUID id) {
		return feedback.list(id);
	}

	@GetMapping("/{id}/feedback/summary")
	List<FeedbackCount> feedbackSummary(@PathVariable UUID id) {
		return feedback.summary(id);
	}

	@PostMapping("/{id}/feedback")
	FeedbackReceipt submitFeedback(@PathVariable UUID id, @RequestBody FeedbackRequest request) {
		if (request.version() == null || request.outcome() == null)
			throw new IllegalArgumentException("version과 outcome이 필요하다");
		return feedback.submitByUser(new FeedbackCommand(id, request.version(), FeedbackOutcome.parse(request.outcome()),
			request.reason(), request.taskId(), null));
	}

	@GetMapping("/{id}/learning")
	List<LearningTrace> traces(@PathVariable UUID id) {
		return learning.traces(id);
	}

	@GetMapping("/learning/findings")
	List<LearningFinding> findings() {
		return learning.findings();
	}

	@PostMapping("/learning/findings/{id}/dismiss")
	ResponseEntity<Void> dismiss(@PathVariable UUID id) {
		learning.dismiss(id);
		return ResponseEntity.noContent().build();
	}
}
