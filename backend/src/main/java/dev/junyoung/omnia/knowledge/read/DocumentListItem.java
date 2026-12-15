package dev.junyoung.omnia.knowledge.read;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record DocumentListItem(UUID id, String title, String summary, List<String> tags, int version,
	OffsetDateTime updatedAt) {

	public DocumentListItem {
		tags = List.copyOf(tags);
	}
}
