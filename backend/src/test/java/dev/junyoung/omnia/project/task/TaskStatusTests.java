package dev.junyoung.omnia.project.task;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("작업 상태 전이")
class TaskStatusTests {

	@Test
	@DisplayName("미완료 상태에서는 다른 모든 상태로 바꿀 수 있다")
	void openStatesCanMoveAnywhere() {
		for (TaskStatus from : new TaskStatus[] {TaskStatus.TODO, TaskStatus.IN_PROGRESS, TaskStatus.BLOCKED}) {
			for (TaskStatus to : TaskStatus.values()) {
				assertThat(from.canChangeTo(to)).isEqualTo(from != to);
			}
		}
	}

	@Test
	@DisplayName("완료된 작업은 TODO로만 재개할 수 있다")
	void doneReopensOnlyToTodo() {
		for (TaskStatus to : TaskStatus.values()) {
			assertThat(TaskStatus.DONE.canChangeTo(to)).isEqualTo(to == TaskStatus.TODO);
		}
	}

	@Test
	@DisplayName("취소된 작업은 다른 상태로 바꿀 수 없다")
	void cancelledIsFinal() {
		for (TaskStatus to : TaskStatus.values()) {
			assertThat(TaskStatus.CANCELLED.canChangeTo(to)).isFalse();
		}
	}
}
