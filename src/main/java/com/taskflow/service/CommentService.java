package com.taskflow.service;

import com.taskflow.dto.request.CreateCommentRequest;
import com.taskflow.dto.response.CommentResponse;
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
public class CommentService {

    private final CommentRepository commentRepository;
    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final OrgMemberRepository orgMemberRepository;
    private final UserRepository userRepository;

    // ─── Create ──────────────────────────────────────────────────────────────

    @Transactional
    public CommentResponse createComment(Long orgId, Long projectId, Long taskId,
                                         CreateCommentRequest request, String email) {
        User currentUser = getUser(email);
        requireWriteAccess(orgId, currentUser.getId());

        getProjectInOrg(projectId, orgId);
        Task task = getTaskInProject(taskId, projectId);

        Comment comment = Comment.builder()
                .content(request.getContent())
                .task(task)
                .createdBy(currentUser)
                .build();

        return mapToResponse(commentRepository.save(comment));
    }

    // ─── Read ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<CommentResponse> getComments(Long orgId, Long projectId,
                                              Long taskId, String email) {
        User currentUser = getUser(email);
        requireMember(orgId, currentUser.getId());

        getProjectInOrg(projectId, orgId);
        getTaskInProject(taskId, projectId);

        return commentRepository.findByTaskIdOrderByCreatedAtAsc(taskId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    // ─── Delete ───────────────────────────────────────────────────────────────

    @Transactional
    public void deleteComment(Long orgId, Long projectId, Long taskId,
                               Long commentId, String email) {
        User currentUser = getUser(email);
        requireMember(orgId, currentUser.getId());

        getProjectInOrg(projectId, orgId);
        getTaskInProject(taskId, projectId);

        Comment comment = commentRepository.findByIdAndTaskId(commentId, taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Comment", commentId));

        requireDeleteAccess(orgId, currentUser.getId(), comment);

        commentRepository.delete(comment);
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

    private OrgMember requireMember(Long orgId, Long userId) {
        return orgMemberRepository.findByUserIdAndOrganizationId(userId, orgId)
                .orElseThrow(() -> new ForbiddenException("You are not a member of this organization"));
    }

    private void requireWriteAccess(Long orgId, Long userId) {
        OrgMember member = requireMember(orgId, userId);
        if (member.getRole() == Role.VIEWER) {
            throw new ForbiddenException("VIEWERs cannot post comments");
        }
    }

    // Owner of the comment OR an ADMIN can delete — new permission pattern vs prior phases.
    private void requireDeleteAccess(Long orgId, Long userId, Comment comment) {
        OrgMember member = requireMember(orgId, userId);
        boolean isOwner = comment.getCreatedBy().getId().equals(userId);
        boolean isAdmin = member.getRole() == Role.ADMIN;
        if (!isOwner && !isAdmin) {
            throw new ForbiddenException("You can only delete your own comments");
        }
    }

    private CommentResponse mapToResponse(Comment comment) {
        return CommentResponse.builder()
                .id(comment.getId())
                .content(comment.getContent())
                .taskId(comment.getTask().getId())
                .createdBy(UserResponse.builder()
                        .id(comment.getCreatedBy().getId())
                        .name(comment.getCreatedBy().getName())
                        .email(comment.getCreatedBy().getEmail())
                        .build())
                .createdAt(comment.getCreatedAt())
                .build();
    }
}
