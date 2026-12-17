package dev.junyoung.omnia.decision.internal.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.ChoiceDecision;
import dev.junyoung.omnia.decision.Decision;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.decision.Decisions;
import dev.junyoung.omnia.decision.Policy;
import dev.junyoung.omnia.decision.ScoreDecision;
import dev.junyoung.omnia.decision.Subject;
import dev.junyoung.omnia.decision.settings.DecisionSettings;
import dev.junyoung.omnia.decision.internal.jev.JevAdapter;
import dev.junyoung.omnia.decision.internal.jev.JevResult;
import dev.junyoung.omnia.decision.internal.model.DecisionStatus;
import dev.junyoung.omnia.decision.internal.model.HistoryEntry;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DecisionService implements Decisions {

	private static final int ERROR_MESSAGE_MAX = 300;

	private final JevAdapter jev;
	private final HistoryRecorder history;
	private final DecisionSettings settings;

	@Override
	public <D extends Decision> D decide(Policy<D> policy, String state, UUID agentId, Subject subject) {
		if (policy == null) {
			throw new IllegalArgumentException("policy must not be null");
		}
		if (state == null || state.isBlank()) {
			throw new IllegalArgumentException("state must not be blank");
		}
		if (!settings.enabled()) throw new DecisionUnavailableException("판단 모델이 꺼져 있다", null);
		long started = System.nanoTime();
		JevResult<D> result;
		try {
			result = jev.evaluate(policy.question(), state);
		} catch (RuntimeException e) {
			history.record(new HistoryEntry(policy.id(), agentId, null, DecisionStatus.FAILED, null, describe(e),
				null, null, millisSince(started), subject));
			throw e;
		}
		history.record(new HistoryEntry(policy.id(), agentId, result.model(), DecisionStatus.SUCCEEDED,
			answer(result.decision()), null, result.inputTokens(), result.outputTokens(), millisSince(started),
			subject));
		return result.decision();
	}

	private static int millisSince(long startedNanos) {
		return (int) ((System.nanoTime() - startedNanos) / 1_000_000);
	}

	/** 원인 예외의 메시지에는 응답 본문이 섞일 수 있어 우리가 만든 메시지만 남긴다. */
	private static String describe(RuntimeException e) {
		String message = e instanceof DecisionUnavailableException && e.getMessage() != null
			? e.getMessage() : e.getClass().getSimpleName();
		return message.length() <= ERROR_MESSAGE_MAX ? message : message.substring(0, ERROR_MESSAGE_MAX);
	}

	private static Map<String, Object> answer(Decision decision) {
		Map<String, Object> answer = new LinkedHashMap<>();
		switch (decision) {
			case BooleanDecision d -> {
				answer.put("type", "boolean");
				answer.put("probability", d.probability());
			}
			case ChoiceDecision d -> {
				answer.put("type", "choice");
				answer.put("choice", d.choice());
				answer.put("probabilities", d.probabilities());
			}
			case ScoreDecision d -> {
				answer.put("type", "score");
				answer.put("score", d.score());
			}
		}
		return answer;
	}
}
