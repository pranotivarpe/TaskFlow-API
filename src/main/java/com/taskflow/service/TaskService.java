package com.taskflow.service;

import com.taskflow.dto.request.CreateTaskRequest;
import com.taskflow.dto.request.UpdateTaskRequest;
import com.taskflow.dto.response.TaskResponse;
import com.taskflow.dto.response.UserResponse;
import com.taskflow.entity.*;
import com.taskflow.exception.ForbiddenException;
import com.taskflow.exception.ResourceNotFoundException;
import com.taskflow.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskService {

    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final OrgMemberRepository orgMemberRepository;
    private final UserRepository userRepository;

    // ─── Create ──────────────────────────────────────────────────────────────

    @Transactional
    public TaskResponse createTask(Long orgId, Long projectId,
                                   CreateTaskRequest request, String email) {
        User currentUser = getUser(email);
        Project project = getProjectInOrg(projectId, orgId);
        requireWriteAccess(orgId, currentUser.getId());

        User assignedTo = resolveAssignee(request.getAssignedToId(), orgId);

        Task task = Task.builder()
                .title(request.getTitle())
                .description(request.getDescription())
                .priority(request.getPriority())   // null → @PrePersist sets MEDIUM
                .status(request.getStatus())       // null → @PrePersist sets TODO
                .dueDate(request.getDueDate())
                .project(project)
                .assignedTo(assignedTo)
                .createdBy(currentUser)
                .build();

        return mapToResponse(taskRepository.save(task));
    }

    // ─── Read: list with optional filters ────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TaskResponse> getTasks(Long orgId, Long projectId,
                                       TaskStatus status, Priority priority,
                                       Long assigneeId, String email) {
        User currentUser = getUser(email);
        getProjectInOrg(projectId, orgId);
        requireMember(orgId, currentUser.getId());

        return taskRepository.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
                .filter(t -> status == null || t.getStatus() == status)
                .filter(t -> priority == null || t.getPriority() == priority)
                .filter(t -> assigneeId == null
                        || (t.getAssignedTo() != null
                            && t.getAssignedTo().getId().equals(assigneeId)))
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    // ─── Read: single task ────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public TaskResponse getTask(Long orgId, Long projectId, Long taskId, String email) {
        User currentUser = getUser(email);
        requireMember(orgId, currentUser.getId());
        return mapToResponse(getTaskInProject(taskId, projectId));
    }

    // ─── Update ───────────────────────────────────────────────────────────────

    @Transactional
    public TaskResponse updateTask(Long orgId, Long projectId, Long taskId,
                                   UpdateTaskRequest request, String email) {
        User currentUser = getUser(email);
        requireWriteAccess(orgId, currentUser.getId());

        Task task = getTaskInProject(taskId, projectId);
        User assignedTo = resolveAssignee(request.getAssignedToId(), orgId);

        task.setTitle(request.getTitle());
        task.setDescription(request.getDescription());
        task.setPriority(request.getPriority());
        task.setStatus(request.getStatus());
        task.setDueDate(request.getDueDate());
        task.setAssignedTo(assignedTo);  // null clears the assignment

        return mapToResponse(taskRepository.save(task));
    }

    // ─── Delete ───────────────────────────────────────────────────────────────

    @Transactional
    public void deleteTask(Long orgId, Long projectId, Long taskId, String email) {
        User currentUser = getUser(email);
        requireAdmin(orgId, currentUser.getId());
        Task task = getTaskInProject(taskId, projectId);
        taskRepository.delete(task);
    }

    // ─── Private helpers ─────────────────────────────────────────────────────

    private User getUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Project getProjectInOrg(Long projectId, Long orgId) {
        return projectRepository.findByIdAndOrganizationId(projectId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Project", projectId));
    }

    private Task getTaskInProject(Long taskId, Long projectId) {
        return taskRepository.findByIdAndProjectId(taskId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Task", taskId));
    }

    // Validates that the assignee is a member of the org before assigning.
    // Returns null if assignedToId is null (unassign).
    private User resolveAssignee(Long assignedToId, Long orgId) {
        if (assignedToId == null) return null;
        if (!orgMemberRepository.existsByUserIdAndOrganizationId(assignedToId, orgId)) {
            throw new RuntimeException("Assignee is not a member of this organization");
        }
        return userRepository.findById(assignedToId)
                .orElseThrow(() -> new ResourceNotFoundException("User", assignedToId));
    }

    private OrgMember requireMember(Long orgId, Long userId) {
        return orgMemberRepository.findByUserIdAndOrganizationId(userId, orgId)
                .orElseThrow(() -> new ForbiddenException("You are not a member of this organization"));
    }

    private void requireWriteAccess(Long orgId, Long userId) {
        OrgMember member = requireMember(orgId, userId);
        if (member.getRole() == Role.VIEWER) {
            throw new ForbiddenException("VIEWERs cannot create or modify tasks");
        }
    }

    private void requireAdmin(Long orgId, Long userId) {
        OrgMember member = requireMember(orgId, userId);
        if (member.getRole() != Role.ADMIN) {
            throw new ForbiddenException("Only ADMIN members can delete tasks");
        }
    }

    private TaskResponse mapToResponse(Task task) {
        UserResponse assignedToResponse = null;
        if (task.getAssignedTo() != null) {
            assignedToResponse = UserResponse.builder()
                    .id(task.getAssignedTo().getId())
                    .name(task.getAssignedTo().getName())
                    .email(task.getAssignedTo().getEmail())
                    .build();
        }

        return TaskResponse.builder()
                .id(task.getId())
                .title(task.getTitle())
                .description(task.getDescription())
                .priority(task.getPriority())
                .status(task.getStatus())
                .dueDate(task.getDueDate())
                .projectId(task.getProject().getId())
                .assignedTo(assignedToResponse)
                .createdBy(UserResponse.builder()
                        .id(task.getCreatedBy().getId())
                        .name(task.getCreatedBy().getName())
                        .email(task.getCreatedBy().getEmail())
                        .build())
                .createdAt(task.getCreatedAt())
                .updatedAt(task.getUpdatedAt())
                .build();
    }
}
