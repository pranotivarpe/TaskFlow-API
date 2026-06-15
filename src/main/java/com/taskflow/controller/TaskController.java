package com.taskflow.controller;

import com.taskflow.dto.request.CreateTaskRequest;
import com.taskflow.dto.request.UpdateTaskRequest;
import com.taskflow.dto.response.TaskResponse;
import com.taskflow.entity.Priority;
import com.taskflow.entity.TaskStatus;
import com.taskflow.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/organizations/{orgId}/projects/{projectId}/tasks")
@RequiredArgsConstructor
@Tag(name = "Tasks", description = "Full task lifecycle — create, assign, filter by status/priority, update, delete.")
public class TaskController {

    private final TaskService taskService;

    @PostMapping
    @Operation(
            summary = "Create a task",
            description = "Creates a task in the specified project. `priority` defaults to MEDIUM and `status` defaults to TODO if not provided. Caller must be MEMBER or ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Task created"),
            @ApiResponse(responseCode = "400", description = "Validation error or assignee not in org"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Caller is VIEWER")
    })
    public ResponseEntity<TaskResponse> create(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long projectId,
            @Valid @RequestBody CreateTaskRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(taskService.createTask(orgId, projectId, request, authentication.getName()));
    }

    @GetMapping
    @Operation(
            summary = "List tasks with optional filters",
            description = """
                    Returns all tasks in the project. All filters are optional and combinable:
                    - `?status=TODO` — filter by status (TODO, IN_PROGRESS, DONE, CANCELLED)
                    - `?priority=HIGH` — filter by priority (LOW, MEDIUM, HIGH, CRITICAL)
                    - `?assignedTo=1` — filter by assignee user ID

                    Results are sorted newest-first.
                    """
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Task list returned"),
            @ApiResponse(responseCode = "400", description = "Invalid enum value for status or priority"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a member of this organization")
    })
    public ResponseEntity<List<TaskResponse>> list(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long projectId,
            @Parameter(description = "Filter by status", example = "TODO") @RequestParam(required = false) TaskStatus status,
            @Parameter(description = "Filter by priority", example = "HIGH") @RequestParam(required = false) Priority priority,
            @Parameter(description = "Filter by assignee user ID", example = "1") @RequestParam(required = false) Long assignedTo,
            Authentication authentication) {
        return ResponseEntity.ok(taskService.getTasks(
                orgId, projectId, status, priority, assignedTo, authentication.getName()));
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Get a task by ID",
            description = "Returns a single task. Task must belong to the specified project."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Task returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a member of this organization"),
            @ApiResponse(responseCode = "404", description = "Task not found in this project")
    })
    public ResponseEntity<TaskResponse> getById(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long projectId,
            @Parameter(description = "Task ID", example = "1") @PathVariable Long id,
            Authentication authentication) {
        return ResponseEntity.ok(taskService.getTask(
                orgId, projectId, id, authentication.getName()));
    }

    @PutMapping("/{id}")
    @Operation(
            summary = "Update a task",
            description = "Full update — send all fields. Set `assignedToId` to `null` to unassign. Caller must be MEMBER or ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Task updated"),
            @ApiResponse(responseCode = "400", description = "Validation error or assignee not in org"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Caller is VIEWER"),
            @ApiResponse(responseCode = "404", description = "Task not found")
    })
    public ResponseEntity<TaskResponse> update(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long projectId,
            @Parameter(description = "Task ID", example = "1") @PathVariable Long id,
            @Valid @RequestBody UpdateTaskRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(taskService.updateTask(
                orgId, projectId, id, request, authentication.getName()));
    }

    @DeleteMapping("/{id}")
    @Operation(
            summary = "Delete a task",
            description = "Permanently deletes the task and all its comments. Caller must be ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Task deleted"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Only ADMIN can delete tasks"),
            @ApiResponse(responseCode = "404", description = "Task not found")
    })
    public ResponseEntity<Void> delete(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long projectId,
            @Parameter(description = "Task ID", example = "1") @PathVariable Long id,
            Authentication authentication) {
        taskService.deleteTask(orgId, projectId, id, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}
