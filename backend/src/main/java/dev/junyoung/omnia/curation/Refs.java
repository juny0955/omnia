package dev.junyoung.omnia.curation;

final class Refs {

	private Refs() {
	}

	/** ref는 생략할 수 있지만 주어졌다면 비어 있으면 안 된다. 앞뒤 공백은 제거한다. */
	static String normalize(String ref) {
		if (ref == null) {
			return null;
		}
		if (ref.isBlank()) {
			throw new IllegalArgumentException("ref must not be blank");
		}
		return ref.strip();
	}
}
