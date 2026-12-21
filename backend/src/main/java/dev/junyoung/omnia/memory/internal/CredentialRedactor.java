package dev.junyoung.omnia.memory.internal;

import java.util.regex.Pattern;

// shortcut: MemoryServiceImpl의 CREDENTIALS와 같은 목록의 사본, 그쪽 수정이 끝나면 이쪽으로 합친다.
public final class CredentialRedactor {

	private static final Pattern[] CREDENTIALS = {
		Pattern.compile("(?i)\\b(api[_-]?key|secret|token|password|passwd|authorization)\\b\\s*[:=]\\s*[^\r\n]+"),
		Pattern.compile("(?i)\\bbearer\\s+[A-Za-z0-9._~+/=-]{16,}"),
		Pattern.compile("\\bsk-[A-Za-z0-9_-]{16,}"),
		Pattern.compile("\\bgh[pousr]_[A-Za-z0-9]{20,}"),
		Pattern.compile("\\bAKIA[0-9A-Z]{16}\\b"),
		Pattern.compile("(?s)-----BEGIN [A-Z ]*PRIVATE KEY-----.*")
	};

	private CredentialRedactor() {
	}

	public static String redact(String text) {
		for (Pattern p : CREDENTIALS)
			text = p.matcher(text).replaceAll("[REDACTED]");
		return text;
	}
}
