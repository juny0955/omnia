package dev.junyoung.omnia.project.context;

import java.util.List;

import dev.junyoung.omnia.project.core.ProjectView;
import dev.junyoung.omnia.project.document.ProjectDocumentSummary;

/** activeTasks는 우선순위 높은 순, recentNotes와 recentActivities는 최신순이다. */
public record ProjectContext(
	ProjectView project,
	List<ProjectDocumentSummary> documents,
	List<ActiveTask> activeTasks,
	List<RecentTaskNote> recentNotes,
	List<RecentActivity> recentActivities
) {
}
