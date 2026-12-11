package dev.junyoung.omnia.ingestion.internal.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.ingestion.submission.InboxSubmission;
import dev.junyoung.omnia.ingestion.submission.InboxSubmitCommand;
import dev.junyoung.omnia.ingestion.submission.SubmissionStatus;
import dev.junyoung.omnia.ingestion.internal.domain.InboxItem;
import dev.junyoung.omnia.ingestion.internal.repository.InboxRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SubmissionService implements InboxSubmission {

	private final InboxRepository inboxRepository;

	@Override
	@Transactional
	public UUID submit(InboxSubmitCommand command) {
		return inboxRepository.save(InboxItem.from(command));
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<SubmissionStatus> findStatus(UUID inboxId, UUID submittedBy) {
		return inboxRepository.findStatus(inboxId, submittedBy);
	}
}
