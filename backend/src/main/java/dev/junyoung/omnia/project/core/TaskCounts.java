package dev.junyoung.omnia.project.core;

public record TaskCounts(int todo, int inProgress, int blocked, int done, int cancelled) {

	public static final TaskCounts EMPTY = new TaskCounts(0, 0, 0, 0, 0);
}
