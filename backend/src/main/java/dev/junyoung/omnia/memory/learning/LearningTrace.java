package dev.junyoung.omnia.memory.learning;

import java.util.UUID;

/** resolution은 PROPOSED·ATTACHED·FINDING, basis는 EXPLICIT(명시적 선호) 또는 INFERRED(에이전트 추론)이다. */
public record LearningTrace(UUID experienceId, String resolution, String basis) {
}
