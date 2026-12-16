package dev.junyoung.omnia.curation.internal.service;

import java.util.EnumMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.administration.InstructionView;
import dev.junyoung.omnia.curation.internal.repository.InstructionRepository;
import dev.junyoung.omnia.curation.internal.repository.InstructionRepository.Version;
import lombok.RequiredArgsConstructor;

/** 도메인별 지침을 버전으로 쌓는다. 가장 높은 버전이 현재 지침이고, 버전이 없거나 복원한 버전이면 코드의 기본 지침을 쓴다. */
@Service
@RequiredArgsConstructor
public class InstructionService {

	static final int BODY_MAX = 20_000;

	private final InstructionRepository instructions;
	private final PromptTemplates templates;

	@Transactional(readOnly = true)
	public InstructionView current(InstructionDomain domain) {
		return instructions.latest(domain).map(v -> view(domain, v)).orElseGet(() -> defaultView(domain, null));
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Map<InstructionDomain, InstructionView> snapshot() {
		var snapshot = new EnumMap<InstructionDomain, InstructionView>(InstructionDomain.class);
		for (InstructionDomain domain : InstructionDomain.values()) {
			snapshot.put(domain, current(domain));
		}
		return Map.copyOf(snapshot);
	}

	@Transactional
	public InstructionView update(InstructionDomain domain, String body) {
		if (body == null || body.isBlank())
			throw new IllegalArgumentException("body must not be blank");
		if (body.length() > BODY_MAX)
			throw new IllegalArgumentException("body must be at most " + BODY_MAX + " characters");
		return view(domain, instructions.insert(domain, body.strip()));
	}

	@Transactional
	public InstructionView restore(InstructionDomain domain) {
		InstructionView current = current(domain);
		if (current.usesDefault())
			return current;
		return view(domain, instructions.insert(domain, null));
	}

	private InstructionView view(InstructionDomain domain, Version version) {
		if (version.body() == null)
			return defaultView(domain, version);
		return new InstructionView(domain, version.version(), version.body(), false, version.createdAt());
	}

	/** 복원한 버전이면 번호와 시각은 남기되 본문은 기본 지침이다. 쓴 지침 이력에는 기본으로 기록한다. */
	private InstructionView defaultView(InstructionDomain domain, Version restored) {
		return new InstructionView(domain, null, templates.defaultInstruction(domain), true,
			restored == null ? null : restored.createdAt());
	}
}
