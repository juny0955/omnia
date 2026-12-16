package dev.junyoung.omnia.curation.internal.executor;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentReader;
import dev.junyoung.omnia.project.document.ProjectDocumentSummary;
import dev.junyoung.omnia.project.document.ProjectDocumentView;

/** 한 항목에서 선택된 프로젝트만 읽는다. */
public class ProjectReadTools {

	private final ProjectDocumentReader reader;
	private final UUID projectId;
	private final ToolLimits limits;
	private final AtomicInteger calls = new AtomicInteger();
	private final Map<UUID, Integer> versions = new ConcurrentHashMap<>();
	private final Set<UUID> truncated = ConcurrentHashMap.newKeySet();

	public ProjectReadTools(ProjectDocumentReader reader, UUID projectId, ToolLimits limits) {
		this.reader = reader;
		this.projectId = Objects.requireNonNull(projectId);
		this.limits = limits;
	}

	public Map<UUID, Integer> readVersions() {
		return Map.copyOf(versions);
	}

	public Set<UUID> truncatedDocumentIds() {
		return Set.copyOf(truncated);
	}

	public record DocumentResult(UUID id, String title, String body, DocumentType type, int version,
		int bodyLength, boolean truncated) {
	}

	public record ListResult(List<ProjectDocumentSummary> documents, int totalDocuments, boolean truncated) {
	}

	@Tool(name = "project_list", description = "선택된 프로젝트의 문서 목록을 읽는다. 잘렸으면 유형으로 좁히고, 본문은 project_get으로 읽는다.")
	public ListResult list(
		@ToolParam(description = "문서 유형. 생략하면 전체", required = false) DocumentType type) {
		countCall();
		List<ProjectDocumentSummary> all = reader.list(projectId, type).stream()
			.filter(d -> projectId.equals(d.projectId())).toList();
		return new ListResult(all.stream().limit(limits.maxSearchResults()).toList(), all.size(),
			all.size() > limits.maxSearchResults());
	}

	@Tool(name = "project_get", description = "선택된 프로젝트의 문서 본문과 버전을 읽는다. 수정하기 전에 반드시 읽어야 한다.")
	public DocumentResult get(@ToolParam(description = "문서 id") UUID id) {
		countCall();
		ProjectDocumentView doc = reader.get(id).filter(d -> projectId.equals(d.projectId()))
			.orElseThrow(() -> new IllegalArgumentException("문서를 찾을 수 없다: " + id));
		boolean isTruncated = doc.body().length() > limits.maxBodyChars();
		String body = isTruncated ? doc.body().substring(0, limits.maxBodyChars()) : doc.body();
		versions.put(doc.id(), doc.version());
		if (isTruncated) {
			truncated.add(doc.id());
		}
		return new DocumentResult(doc.id(), doc.title(), body, doc.type(), doc.version(), doc.body().length(),
			isTruncated);
	}

	private void countCall() {
		if (calls.incrementAndGet() > limits.maxCalls()) {
			throw new IllegalStateException("도구 호출 한도(" + limits.maxCalls() + "회)를 넘었다.");
		}
	}
}
