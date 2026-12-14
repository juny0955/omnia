package dev.junyoung.omnia.runtime.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.runtime.administration.RuntimeAdministration;
import dev.junyoung.omnia.runtime.administration.command.AddScheduleCommand;
import dev.junyoung.omnia.runtime.administration.command.RegisterProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateScheduleCommand;
import dev.junyoung.omnia.runtime.administration.exception.DuplicateProfileException;
import dev.junyoung.omnia.runtime.administration.exception.ProfileNotFoundException;
import dev.junyoung.omnia.runtime.administration.exception.TriggerNotFoundException;
import dev.junyoung.omnia.runtime.administration.summary.ProfileSummary;
import dev.junyoung.omnia.runtime.administration.summary.TriggerSummary;
import dev.junyoung.omnia.runtime.internal.agent.InternalAgents;
import dev.junyoung.omnia.runtime.internal.repository.ProfileRepository;
import dev.junyoung.omnia.runtime.internal.repository.TriggerRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class RuntimeAdministrationService implements RuntimeAdministration {

	private final ProfileRepository profiles;
	private final TriggerRepository triggers;
	private final AgentDirectory agents;
	private final InternalAgents internalAgents;

	@Override
	@Transactional
	public UUID registerProfile(RegisterProfileCommand command) {
		requireSupportedKind(command.kind());
		var agent = agents.find(command.agentId()).orElseThrow(() -> new AgentNotFoundException(command.agentId()));
		if (agent.type() != AgentType.INTERNAL)
			throw new IllegalArgumentException("내부 에이전트에만 프로필을 만들 수 있습니다");
		try {
			return profiles.insert(command);
		} catch (DuplicateKeyException e) {
			throw new DuplicateProfileException(command.name());
		}
	}

	@Override
	@Transactional(readOnly = true)
	public List<ProfileSummary> listProfiles(UUID agentId) {
		return profiles.list(agentId);
	}

	@Override
	@Transactional
	public void updateProfile(UpdateProfileCommand command) {
		requireSupportedKind(command.kind());
		boolean updated;
		try {
			updated = profiles.update(command);
		} catch (DuplicateKeyException e) {
			throw new DuplicateProfileException(command.name());
		}
		if (!updated)
			throw new ProfileNotFoundException(command.profileId());
	}

	@Override
	@Transactional
	public void deleteProfile(UUID profileId) {
		if (!profiles.delete(profileId))
			throw new ProfileNotFoundException(profileId);
	}

	@Override
	@Transactional
	public UUID addSchedule(AddScheduleCommand command) {
		if (!profiles.exists(command.profileId()))
			throw new ProfileNotFoundException(command.profileId());
		return triggers.insertSchedule(command.profileId(), command.cron(), command.zone(), command.enabled());
	}

	@Override
	@Transactional(readOnly = true)
	public List<TriggerSummary> listTriggers(UUID profileId) {
		if (!profiles.exists(profileId))
			throw new ProfileNotFoundException(profileId);
		return triggers.listByProfile(profileId);
	}

	@Override
	@Transactional
	public void updateSchedule(UpdateScheduleCommand command) {
		if (!triggers.updateSchedule(command.triggerId(), command.cron(), command.zone(), command.enabled()))
			throw new TriggerNotFoundException(command.triggerId());
	}

	@Override
	@Transactional
	public void deleteTrigger(UUID triggerId) {
		if (!triggers.delete(triggerId))
			throw new TriggerNotFoundException(triggerId);
	}

	private void requireSupportedKind(String kind) {
		if (!internalAgents.supports(kind))
			throw new IllegalArgumentException("지원하지 않는 kind다: " + kind + " (지원: " + internalAgents.kinds() + ")");
	}
}
