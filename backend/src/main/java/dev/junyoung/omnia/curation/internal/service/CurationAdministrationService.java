package dev.junyoung.omnia.curation.internal.service;
import dev.junyoung.omnia.curation.administration.CurationTuning;
import dev.junyoung.omnia.curation.administration.UpdateTuningCommand;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import dev.junyoung.omnia.curation.administration.CurationAdministration;
import dev.junyoung.omnia.curation.administration.CurationSetting;
import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.administration.InstructionView;
import dev.junyoung.omnia.curation.administration.UpdateSettingCommand;
import dev.junyoung.omnia.curation.internal.model.TriggerType;
import dev.junyoung.omnia.curation.internal.repository.SettingRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class CurationAdministrationService implements CurationAdministration {

	private final SettingRepository settings;
	private final CurationTuningService tuning;
	private final InstructionService instructions;
	private final CurationRunner runner;
	private final AgentDirectory agents;

	@Override
	@Transactional(readOnly = true)
	public CurationTuning getTuning() { return tuning.get(); }

	@Override
	@Transactional
	public void updateTuning(UpdateTuningCommand command) { tuning.update(command); }

	@Override
	@Transactional(readOnly = true)
	public CurationSetting getSetting() {
		return settings.get();
	}

	@Override
	@Transactional
	public void updateSetting(UpdateSettingCommand command) {
		if (command.agentId() != null)
			requireExternalAgent(command.agentId());
		settings.update(command);
	}

	@Override
	public InstructionView getInstruction(InstructionDomain domain) {
		return instructions.current(domain);
	}

	@Override
	public InstructionView updateInstruction(InstructionDomain domain, String body) {
		return instructions.update(domain, body);
	}

	@Override
	public InstructionView restoreInstruction(InstructionDomain domain) {
		return instructions.restore(domain);
	}

	@Override
	public UUID runNow() {
		return runner.runInBackground(TriggerType.MANUAL);
	}

	private void requireExternalAgent(UUID agentId) {
		AgentProfile agent = agents.find(agentId).orElseThrow(() -> new AgentNotFoundException(agentId));
		if (agent.type() != AgentType.EXTERNAL)
			throw new IllegalArgumentException("agent must be an external agent");
		if (!agent.isActive())
			throw new IllegalArgumentException("agent must be active");
		if (!agent.hasPermission(Permission.CURATION_PROCESS))
			throw new IllegalArgumentException("agent must have the " + Permission.CURATION_PROCESS.getValue()
				+ " permission");
	}
}
