package com.taskflow.service;

import com.taskflow.dto.request.CreateTaskRequest;
import com.taskflow.dto.response.TaskResponse;
import com.taskflow.entity.*;
import com.taskflow.exception.ForbiddenException;
import com.taskflow.exception.ResourceNotFoundException;
import com.taskflow.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock private TaskRepository taskRepository;
    @Mock private ProjectRepository projectRepository;
    @Mock private OrgMemberRepository orgMemberRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks
    private TaskService taskService;

    // ─── Test data ────────────────────────────────────────────────────────────

    private User alice;
    private User bob;
    private Organization org;
    private Project project;
    private OrgMember aliceMember;   // MEMBER role
    private OrgMember aliceAdmin;    // ADMIN role
    private OrgMember bobViewer;     // VIEWER role
    private Task todoHighTask;
    private Task inProgressMediumTask;

    @BeforeEach
    void setUp() {
        alice = User.builder().id(1L).name("Alice").email("alice@test.com").passwordHash("hash").build();
        bob   = User.builder().id(2L).name("Bob").email("bob@test.com").passwordHash("hash").build();

        org     = Organization.builder().id(1L).name("Acme Corp").owner(alice).build();
        project = Project.builder().id(1L).name("TaskFlow").organization(org).createdBy(alice).build();

        aliceMember = OrgMember.builder().id(1L).user(alice).organization(org).role(Role.MEMBER).build();
        aliceAdmin  = OrgMember.builder().id(1L).user(alice).organization(org).role(Role.ADMIN).build();
        bobViewer   = OrgMember.builder().id(2L).user(bob).organization(org).role(Role.VIEWER).build();

        todoHighTask = Task.builder()
                .id(1L).title("Fix login bug").description("Users cannot log in on mobile")
                .status(TaskStatus.TODO).priority(Priority.HIGH)
                .project(project).createdBy(alice)
                .build();

        inProgressMediumTask = Task.builder()
                .id(2L).title("Write unit tests").description("Cover service layer")
                .status(TaskStatus.IN_PROGRESS).priority(Priority.MEDIUM)
                .project(project).createdBy(alice)
                .build();
    }

    // ─── createTask ──────────────────────────────────────────────────────────

    @Test
    void createTask_memberRole_savesAndReturnsResponse() {
        CreateTaskRequest request = new CreateTaskRequest();
        request.setTitle("Fix login bug");
        request.setPriority(Priority.HIGH);

        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(projectRepository.findByIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(project));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(aliceMember));
        when(taskRepository.save(any(Task.class))).thenReturn(todoHighTask);

        TaskResponse response = taskService.createTask(1L, 1L, request, "alice@test.com");

        assertThat(response.getTitle()).isEqualTo("Fix login bug");
        assertThat(response.getPriority()).isEqualTo(Priority.HIGH);
        assertThat(response.getStatus()).isEqualTo(TaskStatus.TODO);
        verify(taskRepository).save(any(Task.class));
    }

    @Test
    void createTask_viewerRole_throwsForbiddenException() {
        CreateTaskRequest request = new CreateTaskRequest();
        request.setTitle("New task");

        when(userRepository.findByEmail("bob@test.com")).thenReturn(Optional.of(bob));
        when(projectRepository.findByIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(project));
        when(orgMemberRepository.findByUserIdAndOrganizationId(2L, 1L)).thenReturn(Optional.of(bobViewer));

        assertThatThrownBy(() -> taskService.createTask(1L, 1L, request, "bob@test.com"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("VIEWERs cannot");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void createTask_notOrgMember_throwsForbiddenException() {
        CreateTaskRequest request = new CreateTaskRequest();
        request.setTitle("New task");

        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(projectRepository.findByIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(project));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.createTask(1L, 1L, request, "alice@test.com"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("not a member");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void createTask_projectNotInOrg_throwsResourceNotFoundException() {
        CreateTaskRequest request = new CreateTaskRequest();
        request.setTitle("New task");

        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(projectRepository.findByIdAndOrganizationId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.createTask(1L, 99L, request, "alice@test.com"))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(taskRepository, never()).save(any());
    }

    // ─── getTasks (filter logic) ─────────────────────────────────────────────

    @Test
    void getTasks_noFilters_returnsAllTasksInProject() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(projectRepository.findByIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(project));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(aliceMember));
        when(taskRepository.findByProjectIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(todoHighTask, inProgressMediumTask));

        List<TaskResponse> results = taskService.getTasks(1L, 1L, null, null, null, "alice@test.com");

        assertThat(results).hasSize(2);
    }

    @Test
    void getTasks_filterByStatusTodo_returnsOnlyTodoTasks() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(projectRepository.findByIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(project));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(aliceMember));
        when(taskRepository.findByProjectIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(todoHighTask, inProgressMediumTask));

        List<TaskResponse> results = taskService.getTasks(1L, 1L, TaskStatus.TODO, null, null, "alice@test.com");

        assertThat(results).hasSize(1);
        assertThat(results.get(0).getStatus()).isEqualTo(TaskStatus.TODO);
        assertThat(results.get(0).getTitle()).isEqualTo("Fix login bug");
    }

    @Test
    void getTasks_filterByPriorityHigh_returnsOnlyHighPriorityTasks() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(projectRepository.findByIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(project));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(aliceMember));
        when(taskRepository.findByProjectIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(todoHighTask, inProgressMediumTask));

        List<TaskResponse> results = taskService.getTasks(1L, 1L, null, Priority.HIGH, null, "alice@test.com");

        assertThat(results).hasSize(1);
        assertThat(results.get(0).getPriority()).isEqualTo(Priority.HIGH);
    }

    @Test
    void getTasks_filterByStatusAndPriority_combinesFilters() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(projectRepository.findByIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(project));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(aliceMember));
        when(taskRepository.findByProjectIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(todoHighTask, inProgressMediumTask));

        // status=IN_PROGRESS AND priority=HIGH — no task matches both
        List<TaskResponse> results = taskService.getTasks(
                1L, 1L, TaskStatus.IN_PROGRESS, Priority.HIGH, null, "alice@test.com");

        assertThat(results).isEmpty();
    }

    @Test
    void getTasks_viewerCanReadTasks() {
        // VIEWER role must be allowed to list tasks
        when(userRepository.findByEmail("bob@test.com")).thenReturn(Optional.of(bob));
        when(projectRepository.findByIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(project));
        when(orgMemberRepository.findByUserIdAndOrganizationId(2L, 1L)).thenReturn(Optional.of(bobViewer));
        when(taskRepository.findByProjectIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(todoHighTask));

        List<TaskResponse> results = taskService.getTasks(1L, 1L, null, null, null, "bob@test.com");

        assertThat(results).hasSize(1);
    }

    // ─── deleteTask ───────────────────────────────────────────────────────────

    @Test
    void deleteTask_adminRole_deletesTask() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(aliceAdmin));
        when(taskRepository.findByIdAndProjectId(1L, 1L)).thenReturn(Optional.of(todoHighTask));

        taskService.deleteTask(1L, 1L, 1L, "alice@test.com");

        verify(taskRepository).delete(todoHighTask);
    }

    @Test
    void deleteTask_memberRole_throwsForbiddenException() {
        // MEMBER (not ADMIN) tries to delete
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(aliceMember));

        assertThatThrownBy(() -> taskService.deleteTask(1L, 1L, 1L, "alice@test.com"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Only ADMIN");

        verify(taskRepository, never()).delete(any());
    }

    @Test
    void deleteTask_taskNotFound_throwsResourceNotFoundException() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(orgMemberRepository.findByUserIdAndOrganizationId(1L, 1L)).thenReturn(Optional.of(aliceAdmin));
        when(taskRepository.findByIdAndProjectId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.deleteTask(1L, 1L, 99L, "alice@test.com"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Task");

        verify(taskRepository, never()).delete(any());
    }
}
