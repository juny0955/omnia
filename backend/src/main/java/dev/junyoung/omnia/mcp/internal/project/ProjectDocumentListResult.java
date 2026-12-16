package dev.junyoung.omnia.mcp.internal.project;

import java.util.List;

import dev.junyoung.omnia.project.document.ProjectDocumentSummary;

public record ProjectDocumentListResult(List<ProjectDocumentSummary> documents) {
}
