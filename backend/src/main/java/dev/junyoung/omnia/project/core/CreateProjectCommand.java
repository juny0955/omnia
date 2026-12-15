package dev.junyoung.omnia.project.core;

public record CreateProjectCommand(String name, String description, String goal, String repositoryUrl) {

	public CreateProjectCommand {
		name = ProjectRules.name(name);
		description = description == null ? "" : description;
		goal = goal == null ? "" : goal;
		repositoryUrl = ProjectRules.repositoryUrl(repositoryUrl);
	}
}
