package dev.junyoung.omnia.memory.internal;

import java.util.regex.Pattern;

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

	public static boolean contains(String text) {
		for (Pattern p : CREDENTIALS)
			if (p.matcher(text).find())
				return true;
		return false;
	}

	public static String redact(String text) {
		for (Pattern p : CREDENTIALS)
			text = p.matcher(text).replaceAll("[REDACTED]");
		return text;
	}
}
