package dev.junyoung.omnia.ingestion.internal.service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.internal.repository.HistoryRepository;
import dev.junyoung.omnia.ingestion.internal.repository.InboxRepository;
import dev.junyoung.omnia.ingestion.internal.repository.ProcessingState;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.ingestion.processing.InboxNotFoundException;
import dev.junyoung.omnia.ingestion.processing.InboxNotProcessingException;
import dev.junyoung.omnia.ingestion.processing.InboxProcessing;
import dev.junyoung.omnia.ingestion.processing.ProcessingResult;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProcessingService implements InboxProcessing {

	static final int MAX_ATTEMPTS = 3;
	static final Duration PROCESSING_TIMEOUT = Duration.ofMinutes(10);

	private final InboxRepository inboxRepository;
	private final HistoryRepository historyRepository;

	@Override
	@Transactional
	public Optional<ClaimedInbox> claim() {
		OffsetDateTime staleBefore = inboxRepository.currentTime().minus(PROCESSING_TIMEOUT);
		inboxRepository.failExhaustedStale(staleBefore, MAX_ATTEMPTS);
		return inboxRepository.claimNext(staleBefore, MAX_ATTEMPTS);
	}

	@Override
	@Transactional
	public void release(UUID inboxId) {
		lockProcessing(inboxId);
		inboxRepository.release(inboxId);
	}

	@Override
	@Transactional
	public void complete(UUID inboxId, UUID processedBy, List<ProcessingResult> results) {
		requireAgent(processedBy);
		List<ProcessingResult> safeResults = (results == null) ? List.of() : List.copyOf(results);
		ProcessingState state = lockProcessing(inboxId);
		OffsetDateTime now = inboxRepository.currentTime();

		UUID historyId = historyRepository.insert(inboxId, processedBy, state.attemptCount(),
			InboxStatus.COMPLETED, null, null, state.startedAt(), now);
		historyRepository.insertResults(historyId, safeResults);
		inboxRepository.finishProcessing(inboxId, InboxStatus.COMPLETED, now);
	}

	@Override
	@Transactional
	public void reject(UUID inboxId, UUID processedBy, String reason) {
		requireAgent(processedBy);
		requireText(reason, "reason");
		ProcessingState state = lockProcessing(inboxId);
		OffsetDateTime now = inboxRepository.currentTime();

		historyRepository.insert(inboxId, processedBy, state.attemptCount(),
			InboxStatus.REJECTED, reason.strip(), null, state.startedAt(), now);
		inboxRepository.finishProcessing(inboxId, InboxStatus.REJECTED, now);
	}

	@Override
	@Transactional
	public InboxStatus fail(UUID inboxId, UUID processedBy, String errorMessage) {
		requireAgent(processedBy);
		requireText(errorMessage, "errorMessage");
		ProcessingState state = lockProcessing(inboxId);
		OffsetDateTime now = inboxRepository.currentTime();

		historyRepository.insert(inboxId, processedBy, state.attemptCount(),
			InboxStatus.FAILED, null, errorMessage.strip(), state.startedAt(), now);
		InboxStatus next = (state.attemptCount() >= MAX_ATTEMPTS) ? InboxStatus.FAILED : InboxStatus.PENDING;
		inboxRepository.finishProcessing(inboxId, next, null);
		return next;
	}

	private ProcessingState lockProcessing(UUID inboxId) {
		ProcessingState state = inboxRepository.lockForProcessing(inboxId)
			.orElseThrow(() -> new InboxNotFoundException(inboxId));
		if (state.status() != InboxStatus.PROCESSING) {
			throw new InboxNotProcessingException(inboxId, state.status());
		}
		return state;
	}

	private static void requireAgent(UUID processedBy) {
		if (processedBy == null) {
			throw new IllegalArgumentException("processedBy must not be null");
		}
	}

	private static void requireText(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(name + " must not be blank");
		}
	}
}
