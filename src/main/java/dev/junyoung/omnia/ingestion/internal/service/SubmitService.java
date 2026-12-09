package dev.junyoung.omnia.ingestion.internal.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.ingestion.InboxSubmission;
import dev.junyoung.omnia.ingestion.InboxSubmitCommand;
import dev.junyoung.omnia.ingestion.internal.domain.InboxItem;
import dev.junyoung.omnia.ingestion.internal.repository.InboxRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SubmitService implements InboxSubmission {

	private final InboxRepository inboxRepository;

	@Override
	@Transactional
	public UUID submit(InboxSubmitCommand command) {
		return inboxRepository.save(InboxItem.from(command));
	}
}
