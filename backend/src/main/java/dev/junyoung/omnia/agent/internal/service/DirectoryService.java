package dev.junyoung.omnia.agent.internal.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import dev.junyoung.omnia.agent.internal.repository.AgentRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DirectoryService implements AgentDirectory {

	private final AgentRepository repository;

	@Override
	@Transactional(readOnly = true)
	public Optional<AgentProfile> find(UUID agentId) {
		if (agentId == null) {
			throw new IllegalArgumentException("agentId must not be null");
		}
		return repository.findProfile(agentId);
	}
}
