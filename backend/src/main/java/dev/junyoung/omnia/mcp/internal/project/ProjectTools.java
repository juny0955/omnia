package dev.junyoung.omnia.mcp.internal.project;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.mcp.internal.CurrentAgent;
import dev.junyoung.omnia.mcp.internal.memory.MemoryAudienceResolver;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.mcp.internal.memory.MemoryProposals;
import dev.junyoung.omnia.project.ProjectDocumentNotFoundException;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;
import dev.junyoung.omnia.project.context.ProjectContext;
import dev.junyoung.omnia.project.context.ProjectContextReader;
import dev.junyoung.omnia.project.core.ProjectReader;
import dev.junyoung.omnia.project.core.ProjectStatus;
import dev.junyoung.omnia.project.core.ProjectView;
import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentReader;
import dev.junyoung.omnia.project.document.ProjectDocumentView;
import dev.junyoung.omnia.project.note.AddTaskNoteCommand;
import dev.junyoung.omnia.project.note.NoteType;
import dev.junyoung.omnia.project.note.TaskNoteReader;
import dev.junyoung.omnia.project.note.TaskNoteWriter;
import dev.junyoung.omnia.project.task.CreateTaskCommand;
import dev.junyoung.omnia.project.task.InvalidTaskException;
import dev.junyoung.omnia.project.task.TaskListQuery;
import dev.junyoung.omnia.project.task.TaskPriority;
import dev.junyoung.omnia.project.task.TaskReader;
import dev.junyoung.omnia.project.task.TaskStatus;
import dev.junyoung.omnia.project.task.TaskVersionConflictException;
import dev.junyoung.omnia.project.task.TaskView;
import dev.junyoung.omnia.project.task.TaskWriteResult;
import dev.junyoung.omnia.project.task.TaskWriter;
import dev.junyoung.omnia.project.task.UpdateTaskCommand;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class ProjectTools {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final TypeReference<Map<String, Object>> CONTEXT_OUTPUT = new TypeReference<>() {
	};

	private final ProjectReader projects;
	private final ProjectContextReader contexts;
	private final ProjectDocumentReader documents;
	private final TaskReader tasks;
	private final TaskWriter taskWriter;
	private final TaskNoteReader notes;
	private final TaskNoteWriter noteWriter;
	private final MemoryService memories;
	private final MemoryAudienceResolver audiences;
	private final MemoryProposals memoryProposals;

	@McpTool(
		name = "project_list",
		description = """
			프로젝트 목록을 최근 생성순으로 돌려준다. 기본 상태는 ACTIVE이다.
			프로젝트를 찾은 뒤 project_context에 id를 넣어 현재 맥락을 확인한다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:read')")
	public ProjectListResult projectList(
		@McpToolParam(description = "프로젝트 상태. ACTIVE, COMPLETED, ARCHIVED 중 하나. 생략하면 ACTIVE.", required = false) String status) {
		return projectCall(() -> new ProjectListResult(projects.list(
			status == null ? ProjectStatus.ACTIVE : enumValue(ProjectStatus.class, "status", status))
			.stream().map(ProjectResult::from).toList()));
	}

	@McpTool(
		name = "project_get",
		description = """
			프로젝트의 이름, 설명, 목표, 저장소 주소와 상태를 조회한다. project_list가 돌려준 id를 쓴다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:read')")
	public ProjectResult projectGet(
		@McpToolParam(description = "프로젝트 id") String id) {
		return projectCall(() -> ProjectResult.from(requireProject(uuid("id", id))));
	}

	@McpTool(
		name = "project_context",
		description = """
			프로젝트 작업을 시작하거나 이어받기 전에 먼저 호출한다.
			프로젝트 목표, 문서 목록, 활성 작업, 최근 HANDOFF·BLOCKER 기록과 활동을 돌려준다.
			memory:read 권한이 있으면 이 프로젝트에 적용되는 승인된 활성 규칙을 memories로 함께 돌려준다.
			memories는 범위가 좁은 순(PROJECT, MACHINE, GLOBAL)이며 각 규칙에 scope가 있다. 같은 행동에 대해 규칙이 서로 다르면 범위가 좁은 쪽(PROJECT > MACHINE > GLOBAL)을 따른다.
			필요한 문서는 project_document_get으로 읽고, 작업을 수정하기 전에 project_task_get으로 설명, 기록, 최신 version을 확인한다.
			작업을 시작하면 project_task_update로 IN_PROGRESS로 바꾼다. IN_PROGRESS는 진행 표시이며 다른 에이전트의 작업을 막는 잠금이 아니다.
			진행 중에는 PROGRESS·BLOCKER, 중단하거나 넘길 때는 한 일·남은 일·주의할 점을 HANDOFF로 남긴다.
			완료하면 RESULT를 남기고 DONE으로 바꾼다. 대화 전문이나 비밀값은 기록하지 않는다.
			memoryProposals에 검토 대기 메모리 제안의 유형별 건수(pendingByType)와 아직 안내하지 않은 건수(newCount)가 있을 수 있다.
			작업을 시작할 때는 중요한 충돌이 있을 때만 알리고, 작업 중에는 알리지 않는다. 완료할 때 newCount가 0보다 클 때만 새 건수를 한 번 안내한다.
			같은 제안은 version이 바뀌기 전에는 다시 알리지 않는다. 사용자가 요청하면 memory_proposal_list로 목록을 보여 준다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:read')")
	public Map<String, Object> projectContext(
		@McpToolParam(description = "project_list가 돌려준 프로젝트 id") String projectId) {
		return projectCall(() -> {
			UUID id = uuid("projectId", projectId);
			ProjectContext context = contexts.get(id);
			// 공개 결과의 null 필드를 유지할 수 있도록 객체 스키마를 사용한다.
			Map<String, Object> output = JSON.convertValue(context, CONTEXT_OUTPUT);
			var agent = CurrentAgent.get();
			if (agent.permissions().contains(Permission.MEMORY_READ)) {
				output.put("memories", memories.search(audiences.resolve(agent, context.project().id(), null), null));
			}
			var notice = memoryProposals.notice(CurrentAgent.get(), id);
			if (notice != null) {
				output.put("memoryProposals", notice);
			}
			return output;
		});
	}

	@McpTool(
		name = "project_document_list",
		description = """
			프로젝트 문서의 id, 제목, 유형, version을 최근 수정순으로 돌려준다.
			읽을 문서를 고른 뒤 project_document_get으로 본문을 읽는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:read')")
	public ProjectDocumentListResult projectDocumentList(
		@McpToolParam(description = "프로젝트 id") String projectId,
		@McpToolParam(description = "문서 유형. CONTEXT, DESIGN, DECISION, NOTE 중 하나. 생략하면 모든 유형.", required = false) String type) {
		return projectCall(() -> {
			UUID id = requireProject(uuid("projectId", projectId)).id();
			return new ProjectDocumentListResult(documents.list(id, enumValue(DocumentType.class, "type", type)));
		});
	}

	@McpTool(
		name = "project_document_get",
		description = """
			프로젝트 문서 하나를 본문과 version까지 함께 읽는다.
			설계, 결정, 규칙을 보존할 때는 inbox_submit으로 제출하고 metadata.projectId에 프로젝트 id를 넣는다. Curator가 검토한다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:read')")
	public ProjectDocumentView projectDocumentGet(
		@McpToolParam(description = "project_context 또는 project_document_list가 돌려준 문서 id") String id) {
		return projectCall(() -> {
			UUID documentId = uuid("id", id);
			return documents.get(documentId).orElseThrow(() -> new ProjectDocumentNotFoundException(documentId));
		});
	}

	@McpTool(
		name = "project_task_list",
		description = """
			프로젝트의 작업을 우선순위 높은 순으로 조회한다. 같은 우선순위에서는 먼저 만든 작업이 앞선다.
			각 작업의 id와 version을 포함한다. 이어받을 작업의 상세와 기록은 project_task_get으로 읽는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:read')")
	public ProjectTaskListResult projectTaskList(
		@McpToolParam(description = "프로젝트 id") String projectId,
		@McpToolParam(description = "작업 상태. TODO, IN_PROGRESS, BLOCKED, DONE, CANCELLED 중 하나. 생략하면 모든 상태.", required = false) String status) {
		return projectCall(() -> {
			UUID id = requireProject(uuid("projectId", projectId)).id();
			return new ProjectTaskListResult(tasks.list(new TaskListQuery(id,
				enumValue(TaskStatus.class, "status", status), null)).stream().map(TaskResult::from).toList());
		});
	}

	@McpTool(
		name = "project_task_get",
		description = """
			작업의 설명과 최신 version, 바로 아래 하위 작업, 최신순 작업 기록을 읽는다.
			작업을 이어받거나 수정하기 전에 호출한다. project_task_update의 expectedVersion에는 이 도구가 돌려준 version을 넣는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:read')")
	public ProjectTaskResult projectTaskGet(
		@McpToolParam(description = "project_context 또는 project_task_list가 돌려준 작업 id") String id) {
		return projectCall(() -> {
			UUID taskId = uuid("id", id);
			TaskView task = tasks.get(taskId).orElseThrow(() -> new TaskNotFoundException(taskId));
			return new ProjectTaskResult(TaskResult.from(task),
				tasks.children(taskId).stream().map(TaskResult::from).toList(),
				notes.list(taskId).stream().map(TaskNoteResult::from).toList());
		});
	}

	@McpTool(
		name = "project_task_create",
		description = """
			project_context를 읽고 새 작업이 필요할 때 호출한다. 새 작업은 TODO로 생성되며 id와 version을 돌려준다.
			같은 프로젝트의 작업을 parentId로 지정해 하위 작업을 만들 수 있다. 대화 전문이나 비밀값은 적지 않는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:task:write')")
	public TaskWriteResult projectTaskCreate(
		@McpToolParam(description = "프로젝트 id") String projectId,
		@McpToolParam(description = "작업 제목. 공백만 입력할 수 없으며 최대 200자.") String title,
		@McpToolParam(description = "작업 설명", required = false) String description,
		@McpToolParam(description = "LOW, MEDIUM, HIGH, URGENT 중 하나. 생략하면 MEDIUM.", required = false) String priority,
		@McpToolParam(description = "같은 프로젝트의 상위 작업 id. 생략하면 최상위 작업.", required = false) String parentId) {
		return projectCall(() -> taskWriter.create(new CreateTaskCommand(uuid("projectId", projectId),
			optionalUuid("parentId", parentId), title, description, enumValue(TaskPriority.class, "priority", priority),
			CurrentAgent.get().agentId())));
	}

	@McpTool(
		name = "project_task_update",
		description = """
			작업의 내용, 상태, 우선순위 또는 상위 작업을 바꾼다.
			수정하기 전에 project_task_get으로 설명과 기록을 읽고 최신 version을 expectedVersion에 넣는다.
			버전이 충돌하면 project_task_get으로 다시 조회해 변경 내용을 확인한 뒤 재시도한다.
			생략한 필드는 그대로 둔다. 최상위로 옮기려면 parentId를 생략하고 detachFromParent를 true로 준다.
			TODO, IN_PROGRESS, BLOCKED 사이에서는 자유롭게 전이할 수 있고, 이 상태들에서 DONE 또는 CANCELLED로 바꿀 수 있다.
			DONE은 TODO로만 재개할 수 있고 CANCELLED는 종료 상태이다.
			시작할 때 IN_PROGRESS로 바꾼다. 진행 표시이며 다른 에이전트의 작업을 막는 잠금이 아니다.
			완료하면 project_task_note_add로 RESULT를 남기고 DONE으로 바꾼다. 대화 전문이나 비밀값은 적지 않는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = true,
			idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:task:write')")
	public TaskWriteResult projectTaskUpdate(
		@McpToolParam(description = "작업 id") String id,
		@McpToolParam(description = "project_task_get으로 확인한 최신 version") Integer expectedVersion,
		@McpToolParam(description = "새 제목. 공백만 입력할 수 없으며 최대 200자.", required = false) String title,
		@McpToolParam(description = "새 작업 설명. 빈 문자열을 주면 설명을 지운다.", required = false) String description,
		@McpToolParam(description = "TODO, IN_PROGRESS, BLOCKED, DONE, CANCELLED 중 하나.", required = false) String status,
		@McpToolParam(description = "LOW, MEDIUM, HIGH, URGENT 중 하나.", required = false) String priority,
		@McpToolParam(description = "같은 프로젝트의 새 상위 작업 id", required = false) String parentId,
		@McpToolParam(description = "true이면 최상위로 옮긴다. parentId와 함께 쓸 수 없다.", required = false) Boolean detachFromParent) {
		return projectCall(() -> {
			if (expectedVersion == null || expectedVersion < 1) {
				throw new ToolInputException("expectedVersion은 1 이상의 정수여야 한다.");
			}
			return taskWriter.update(new UpdateTaskCommand(uuid("id", id), expectedVersion, title, description,
				enumValue(TaskStatus.class, "status", status), enumValue(TaskPriority.class, "priority", priority),
				optionalUuid("parentId", parentId), Boolean.TRUE.equals(detachFromParent), CurrentAgent.get().agentId()));
		});
	}

	@McpTool(
		name = "project_task_note_add",
		description = """
			협업에 필요한 작업 기록을 추가한다.
			진행 중에는 PROGRESS로 진척을, BLOCKER로 막힌 원인을 남긴다.
			중단하거나 넘길 때는 HANDOFF에 한 일, 남은 일, 주의할 점을 쓴다.
			완료하면 RESULT를 남기고 project_task_update로 DONE으로 바꾼다. 일반 메모는 COMMENT로 남긴다.
			대화 전문, 인증 정보, 비밀값은 기록하지 않는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('project:task:write')")
	public TaskNoteAddResult projectTaskNoteAdd(
		@McpToolParam(description = "기록을 남길 작업 id") String taskId,
		@McpToolParam(description = "COMMENT, PROGRESS, BLOCKER, HANDOFF, RESULT 중 하나.") String type,
		@McpToolParam(description = "공백이 아닌 작업 기록 본문") String body) {
		return projectCall(() -> new TaskNoteAddResult(noteWriter.add(new AddTaskNoteCommand(uuid("taskId", taskId),
			CurrentAgent.get().agentId(), enumValue(NoteType.class, "type", type), body))));
	}

	private ProjectView requireProject(UUID id) {
		return projects.get(id).orElseThrow(() -> new ProjectNotFoundException(id));
	}

	private static UUID uuid(String field, String value) {
		if (value != null) {
			try {
				UUID id = UUID.fromString(value);
				if (id.toString().equalsIgnoreCase(value)) {
					return id;
				}
			} catch (IllegalArgumentException ignored) {
			}
		}
		throw new ToolInputException(field + "에 올바른 UUID를 넣어야 한다.");
	}

	private static UUID optionalUuid(String field, String value) {
		return value == null ? null : uuid(field, value);
	}

	private static <E extends Enum<E>> E enumValue(Class<E> type, String field, String value) {
		if (value == null) {
			return null;
		}
		try {
			return Enum.valueOf(type, value);
		} catch (IllegalArgumentException e) {
			throw new ToolInputException(field + "에 허용된 값은 " + Arrays.toString(type.getEnumConstants()) + "이다.");
		}
	}

	private static <T> T projectCall(Supplier<T> call) {
		try {
			return call.get();
		} catch (ToolInputException e) {
			throw e;
		} catch (ProjectNotFoundException e) {
			throw new ToolInputException("프로젝트를 찾을 수 없다. project_list에서 프로젝트 id를 확인한다.");
		} catch (ProjectDocumentNotFoundException e) {
			throw new ToolInputException("문서를 찾을 수 없다. project_document_list에서 문서 id를 확인한다.");
		} catch (TaskNotFoundException e) {
			throw new ToolInputException("작업을 찾을 수 없다. project_task_list에서 대상 또는 상위 작업 id를 확인한다.");
		} catch (TaskVersionConflictException e) {
			throw new ToolInputException("작업 version이 충돌했다. project_task_get으로 다시 조회해 변경 내용을 확인한 뒤 재시도한다.");
		} catch (InvalidTaskException e) {
			throw new ToolInputException(invalidTaskMessage(e));
		} catch (IllegalArgumentException e) {
			throw new ToolInputException(switch (e.getMessage() == null ? "" : e.getMessage()) {
				case "title must not be blank" -> "title에 공백이 아닌 제목을 넣어야 한다.";
				case "title must be at most 200 characters" -> "title은 최대 200자이다.";
				case "parentId and detachFromParent are mutually exclusive" ->
					"parentId와 detachFromParent=true를 함께 쓸 수 없다.";
				case "at least one field must be provided" -> "수정할 필드를 하나 이상 지정해야 한다.";
				case "type must not be null" -> "type에 기록 유형을 넣어야 한다.";
				case "body must not be blank" -> "body에 공백이 아닌 기록 내용을 넣어야 한다.";
				default -> unexpectedError(e);
			});
		} catch (RuntimeException e) {
			throw new ToolInputException(unexpectedError(e));
		}
	}

	private static String invalidTaskMessage(InvalidTaskException e) {
		String message = e.getMessage();
		if (message != null && message.startsWith("parent task belongs to another project:")) {
			return "parentId는 같은 프로젝트의 작업이어야 한다.";
		}
		if (message != null && message.startsWith("parent would create a cycle:")) {
			return "작업 자신이나 하위 작업을 parentId로 지정하면 순환이 생긴다. 다른 상위 작업을 선택한다.";
		}
		if (message != null && message.startsWith("cannot change status from ")) {
			return "허용되지 않는 상태 전이이다. project_task_get으로 현재 상태를 확인한다. "
				+ "DONE은 TODO로만 바꿀 수 있고 CANCELLED는 종료 상태이다.";
		}
		return unexpectedError(e);
	}

	private static String unexpectedError(RuntimeException e) {
		log.error("프로젝트 MCP 도구 처리 실패", e);
		return "프로젝트 요청을 처리하지 못했다.";
	}

	private static final class ToolInputException extends IllegalArgumentException {

		private ToolInputException(String message) {
			super(message);
		}
	}
}
