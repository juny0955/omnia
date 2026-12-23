package dev.junyoung.omnia.curation.internal.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.curation.administration.MemoryCurationAdministration;
import dev.junyoung.omnia.curation.administration.MemoryCurationRunNotFoundException;
import dev.junyoung.omnia.curation.administration.UpdateMemoryCurationSetting;
import dev.junyoung.omnia.curation.internal.repository.MemoryRunRepository;
import dev.junyoung.omnia.curation.internal.repository.MemorySettingRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class MemoryCurationAdministrationService implements MemoryCurationAdministration {
	private final MemorySettingRepository settings;
	private final MemoryRunRepository runs;
	private final MemoryCurationRunner runner;

	@Override
	public Setting getSetting() {
		var s = settings.get();
		return new Setting(s.enabled(), s.modelId(), s.cron(), s.zone(), s.timeoutSeconds(), s.updatedAt());
	}

	@Override
	@Transactional
	public void updateSetting(UpdateMemoryCurationSetting command) {
		String zone = command.zone() == null ? settings.get().zone() : command.zone();
		settings.update(new MemorySettingRepository.Setting(command.enabled(), command.cron(), zone,
			command.llmModelId(), command.timeoutSeconds(), null));
	}

	@Override
	public UUID runNow() { return runner.start(null); }

	@Override
	public List<Run> listRuns(String status, Integer limit, Integer offset) {
		if (status != null) {
			status = status.strip().toUpperCase(java.util.Locale.ROOT);
			if (!Set.of("RUNNING", "SUCCEEDED", "FAILED", "SKIPPED").contains(status)) throw new IllegalArgumentException("invalid status");
		}
		int n = limit == null ? 50 : limit;
		int skip = offset == null ? 0 : offset;
		if (n < 1 || n > 200) throw new IllegalArgumentException("limit must be between 1 and 200");
		if (skip < 0) throw new IllegalArgumentException("offset must not be negative");
		return runs.list(status, n, skip);
	}

	@Override
	public Run getRun(UUID id) { return runs.find(id).orElseThrow(() -> new MemoryCurationRunNotFoundException(id)); }
}
