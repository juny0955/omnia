package dev.junyoung.omnia.memory.internal.feedback;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.memory.feedback.FeedbackCommand;

/** 피드백 수락 규칙. 저장소 없이 판단할 수 있는 부분만 모았다. */
final class FeedbackRules {

	static final int MAX_REASON = 200;
	private static final int MAX_REQUEST_ID = 100;
	/** 제공된 적이 있는 상태. 후보·거절 메모리는 에이전트에게 제공되지 않는다. */
	private static final Set<String> FEEDBACK_STATUSES = Set.of("ACTIVE", "SUSPENDED", "ARCHIVED");
	private static final Pattern SENSITIVE = Pattern.compile("(?i)bearer\\s+\\S{8,}"
		+ "|(password|passwd|secret|token|api[_-]?key)\\s*[:=]\\s*\\S+"
		+ "|[\\w.+-]+@[\\w-]+\\.[\\w.]+|\\bsk-[A-Za-z0-9]{16,}|[A-Za-z0-9_\\-]{32,}");

	private FeedbackRules() {
	}

	static boolean acceptsStatus(String status) {
		return FEEDBACK_STATUSES.contains(status);
	}

	/** 메모리의 적용 범위가 audience에 해당하는지. 확인할 수 없는 값은 적용되지 않는 것으로 본다. */
	static boolean applies(String scope, String scopeKey, MemoryAudience audience) {
		return switch (scope) {
			case "GLOBAL" -> true;
			case "PROJECT" -> matches(scopeKey, audience.projectId());
			case "MACHINE" -> matches(scopeKey, audience.machineId());
			case "TOOL" -> audience.tool() != null && audience.tool().equals(scopeKey);
			default -> false;
		};
	}

	private static boolean matches(String scopeKey, UUID id) {
		return id != null && id.toString().equals(scopeKey);
	}

	static String cleanReason(String reason) {
		String text = reason == null ? "" : reason.strip();
		if (text.length() > MAX_REASON)
			throw new IllegalArgumentException("사유는 " + MAX_REASON + "자 이하여야 한다");
		if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0)
			throw new IllegalArgumentException("사유는 한 줄이어야 한다. 대화 전문은 보내지 않는다");
		if (SENSITIVE.matcher(text).find())
			throw new IllegalArgumentException("사유에 비밀값이나 개인 정보로 보이는 내용이 있다");
		return text;
	}

	/** 같은 작업·요청의 재전송이 같은 키가 된다. */
	static String dedupKey(FeedbackCommand command, String reason) {
		if (command.taskId() != null)
			return "task:" + command.taskId();
		String requestId = command.requestId() == null ? "" : command.requestId().strip();
		if (requestId.length() > MAX_REQUEST_ID)
			throw new IllegalArgumentException("requestId는 " + MAX_REQUEST_ID + "자 이하여야 한다");
		if (!requestId.isEmpty())
			return "request:" + requestId;
		return "content:" + sha256(command.outcome() + "|" + reason);
	}

	static String sha256(String value) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
