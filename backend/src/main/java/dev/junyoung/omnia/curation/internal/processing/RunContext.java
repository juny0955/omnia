package dev.junyoung.omnia.curation.internal.processing;
import dev.junyoung.omnia.curation.internal.service.TuningSnapshot;

import java.time.Duration;
import java.util.UUID;
import java.util.function.BiFunction;

import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor;

/** 프롬프트를 선택할 때 실행에 사용한 지침 버전도 기록한다. */
public record RunContext(UUID agentId, CurationExecutor.Session session,
	CurationExecutor.ProjectSession projectSession, BiFunction<InstructionDomain, Boolean, String> prompt,
	Duration itemTimeout, TuningSnapshot tuning) {
}
