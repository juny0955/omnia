package dev.junyoung.omnia.api.internal.controller;

final class EnumValues {

	private EnumValues() {
	}

	/** null은 그대로 돌려준다. */
	static <E extends Enum<E>> E parse(Class<E> type, String value, String label) {
		if (value == null) {
			return null;
		}
		try {
			return Enum.valueOf(type, value);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("unknown " + label + ": " + value);
		}
	}
}
