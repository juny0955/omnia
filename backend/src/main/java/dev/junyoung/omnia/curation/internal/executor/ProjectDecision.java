package dev.junyoung.omnia.curation.internal.executor;

import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.project.document.DocumentType;

/** 프로젝트 문서의 생성과 수정 제안. */
public record ProjectDecision(Action action, String reason, List<Change> changes) {
	public enum Action { COMPLETE, REJECT }
	public enum ChangeType { CREATE, UPDATE }
	public record Change(ChangeType type, UUID id, String title, String body, DocumentType documentType) {
	}
}
