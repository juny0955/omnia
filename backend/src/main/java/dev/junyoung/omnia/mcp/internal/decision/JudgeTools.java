package dev.junyoung.omnia.mcp.internal.decision;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.BooleanQuestion;
import dev.junyoung.omnia.decision.ChoiceDecision;
import dev.junyoung.omnia.decision.ChoiceQuestion;
import dev.junyoung.omnia.decision.Decision;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.decision.Decisions;
import dev.junyoung.omnia.decision.Policy;
import dev.junyoung.omnia.decision.Question;
import dev.junyoung.omnia.decision.ScoreDecision;
import dev.junyoung.omnia.decision.ScoreQuestion;
import dev.junyoung.omnia.decision.settings.DecisionSettings;
import dev.junyoung.omnia.mcp.internal.CurrentAgent;
import lombok.RequiredArgsConstructor;

/**
 * 판단 전용 모델에 질문하는 도구 셋. 세 도구는 질문 유형만 다르고 권한, 정책 id, 호출 방식은 같다.
 * 결과는 확률이나 점수일 뿐이며 임계값과 후속 행동은 호출자가 정한다.
 */
@Component
@RequiredArgsConstructor
public class JudgeTools {

	static final String POLICY_ID = "mcp.adhoc";

	private final Decisions decisions;
	private final DecisionSettings settings;
	private final DecisionRateLimiter rateLimiter;
	private final DecisionToolProperties properties;

	@McpTool(
		name = "judge_boolean",
		description = """
			텍스트 하나에 대한 예/아니오 질문을 판단 전용 모델로 빠르게 판단한다. 참일 확률(0~1)을 돌려준다.
			필터링, 분류, 사전 점검처럼 짧고 정해진 질문에 쓴다. 이유를 설명하거나 글을 생성하지 않으며,
			긴 추론이 필요한 일에는 쓰지 않는다.
			예: "이 메시지는 스팸인가?", "이 로그 줄은 오류를 나타내는가?", "이 요청은 코드 변경을 요구하는가?"

			사용 규칙:
			- 결과는 확률일 뿐이며 판단이 틀릴 수 있다. 임계값과 후속 행동은 호출자가 정한다.
			- 결과를 권한이나 안전의 근거로 쓰지 않는다.
			- state는 외부 서비스로 전송된다. 인증 정보, 비밀 키, 개인 정보는 넣지 않는다.
			- trueCriteria와 falseCriteria에 참과 거짓의 기준을 구체적으로 적을수록 정확하다.
			- 호출량이 제한되어 있어 같은 판단을 반복해서 부르지 않는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = true))
	@PreAuthorize("hasAuthority('decision:evaluate')")
	public BooleanJudgeResult judgeBoolean(
		@McpToolParam(description = "판단할 텍스트") String state,
		@McpToolParam(description = "예/아니오로 답할 수 있는 질문") String instructions,
		@McpToolParam(description = "참으로 볼 기준", required = false) String trueCriteria,
		@McpToolParam(description = "거짓으로 볼 기준", required = false) String falseCriteria) {
		checkState(state);
		checkLength("instructions", instructions, properties.maxTextChars());
		checkLength("trueCriteria", trueCriteria, properties.maxTextChars());
		checkLength("falseCriteria", falseCriteria, properties.maxTextChars());
		BooleanDecision decision = decide(new BooleanQuestion(instructions, trueCriteria, falseCriteria), state);
		return new BooleanJudgeResult(decision.probability());
	}

	@McpTool(
		name = "judge_choice",
		description = """
			텍스트 하나가 주어진 선택지 중 무엇에 해당하는지 판단 전용 모델로 빠르게 고른다. 선택과 선택지별 확률을 돌려준다.
			분류와 라우팅처럼 선택지가 정해진 질문에 쓴다. 이유를 설명하거나 글을 생성하지 않는다.
			예: 문의를 billing, bug, feature 중에서 고른다. 메시지의 어조를 긍정, 중립, 부정 중에서 고른다.

			사용 규칙:
			- 결과는 확률일 뿐이며 판단이 틀릴 수 있다. 임계값과 후속 행동은 호출자가 정한다.
			- 결과를 권한이나 안전의 근거로 쓰지 않는다.
			- state는 외부 서비스로 전송된다. 인증 정보, 비밀 키, 개인 정보는 넣지 않는다.
			- 선택지마다 설명을 구체적으로 적을수록 정확하다.
			- 호출량이 제한되어 있어 같은 판단을 반복해서 부르지 않는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = true))
	@PreAuthorize("hasAuthority('decision:evaluate')")
	public ChoiceJudgeResult judgeChoice(
		@McpToolParam(description = "판단할 텍스트") String state,
		@McpToolParam(description = "무엇을 고르는지 묻는 질문") String instructions,
		@McpToolParam(description = "선택지 이름과 그 설명. 2개 이상") Map<String, String> choices) {
		checkState(state);
		checkLength("instructions", instructions, properties.maxTextChars());
		if (choices != null) {
			checkCount("choices", choices.size());
			choices.forEach((name, description) -> {
				checkLength("choices의 이름", name, properties.maxTextChars());
				checkLength("choices의 설명", description, properties.maxTextChars());
			});
		}
		ChoiceDecision decision = decide(new ChoiceQuestion(instructions, choices), state);
		return new ChoiceJudgeResult(decision.choice(), decision.probabilities());
	}

	@McpTool(
		name = "judge_score",
		description = """
			텍스트 하나를 단계로 평가해 점수를 돌려준다. 점수는 0부터 시작하는 단계 번호를 기준으로 한 값이다.
			우선순위, 긴급도, 품질 같이 정도를 매기는 질문에 쓴다. 이유를 설명하거나 글을 생성하지 않는다.
			예: levels가 [낮음, 보통, 높음]이면 점수는 0~2 사이이고 1.4는 보통과 높음 사이다.

			사용 규칙:
			- 결과는 점수일 뿐이며 판단이 틀릴 수 있다. 임계값과 후속 행동은 호출자가 정한다.
			- 결과를 권한이나 안전의 근거로 쓰지 않는다.
			- state는 외부 서비스로 전송된다. 인증 정보, 비밀 키, 개인 정보는 넣지 않는다.
			- 단계마다 설명을 구체적으로 적을수록 정확하다.
			- 호출량이 제한되어 있어 같은 판단을 반복해서 부르지 않는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = true))
	@PreAuthorize("hasAuthority('decision:evaluate')")
	public ScoreJudgeResult judgeScore(
		@McpToolParam(description = "판단할 텍스트") String state,
		@McpToolParam(description = "무엇을 평가하는지 묻는 질문") String instructions,
		@McpToolParam(description = "낮은 단계부터 순서대로 적은 단계 설명. 2개 이상") List<String> levels) {
		checkState(state);
		checkLength("instructions", instructions, properties.maxTextChars());
		if (levels != null) {
			checkCount("levels", levels.size());
			levels.forEach(level -> checkLength("levels의 설명", level, properties.maxTextChars()));
		}
		ScoreDecision decision = decide(new ScoreQuestion(instructions, levels), state);
		return new ScoreJudgeResult(decision.score());
	}

	/**
	 * 입력 검사를 모두 통과한 요청만 호출량으로 센다. 프레임워크가 도구 오류에 원인 예외의 메시지까지 붙이므로,
	 * 응답 내용이 섞일 수 있는 원인은 떼고 우리가 만든 메시지만 에이전트에게 보낸다.
	 */
	private <D extends Decision> D decide(Question<D> question, String state) {
		if (!settings.enabled()) throw new DecisionUnavailableException("판단 모델이 꺼져 있습니다. 직접 판단하세요.", null);
		UUID agentId = CurrentAgent.get().agentId();
		Duration wait = rateLimiter.acquire(agentId);
		if (!wait.isZero())
			throw new RateLimitExceededException(wait);
		try {
			return decisions.decide(new Policy<>(POLICY_ID, question), state, agentId);
		} catch (DecisionUnavailableException e) {
			throw new DecisionUnavailableException(e.getMessage(), null);
		}
	}

	private void checkState(String state) {
		if (state == null || state.isBlank())
			throw new IllegalArgumentException("state가 비어 있다");
		checkLength("state", state, properties.maxStateChars());
	}

	private static void checkLength(String name, String value, int max) {
		if (value != null && value.length() > max)
			throw new IllegalArgumentException(name + "이(가) 너무 길다: 최대 " + max + "자");
	}

	private void checkCount(String name, int count) {
		if (count > properties.maxOptions())
			throw new IllegalArgumentException(name + "이(가) 너무 많다: 최대 " + properties.maxOptions() + "개");
	}
}
