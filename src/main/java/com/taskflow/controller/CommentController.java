package com.taskflow.controller;

import com.taskflow.dto.request.CreateCommentRequest;
import com.taskflow.dto.response.CommentResponse;
import com.taskflow.service.CommentService;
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
@RequestMapping("/api/organizations/{orgId}/projects/{projectId}/tasks/{taskId}/comments")
@RequiredArgsConstructor
@Tag(name = "Comments", description = "Comment threads on tasks. Comments are ordered oldest-first (thread order). Only the comment author or an ADMIN can delete.")
public class CommentController {

    private final CommentService commentService;

    @PostMapping
    @Operation(
            summary = "Post a comment on a task",
            description = "Adds a comment to the specified task. Caller must be MEMBER or ADMIN (VIEWERs cannot comment)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Comment posted"),
            @ApiResponse(responseCode = "400", description = "Validation error (blank content)"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Caller is VIEWER, or not a member")
    })
    public ResponseEntity<CommentResponse> create(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long projectId,
            @Parameter(description = "Task ID", example = "1") @PathVariable Long taskId,
            @Valid @RequestBody CreateCommentRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(commentService.createComment(
                        orgId, projectId, taskId, request, authentication.getName()));
    }

    @GetMapping
    @Operation(
            summary = "List all comments on a task",
            description = "Returns the full comment thread, sorted oldest-first. Caller must be a member (any role)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Comment list returned (empty array if none)"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a member of this organization"),
            @ApiResponse(responseCode = "404", description = "Task not found")
    })
    public ResponseEntity<List<CommentResponse>> list(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long projectId,
            @Parameter(description = "Task ID", example = "1") @PathVariable Long taskId,
            Authentication authentication) {
        return ResponseEntity.ok(commentService.getComments(
                orgId, projectId, taskId, authentication.getName()));
    }

    @DeleteMapping("/{commentId}")
    @Operation(
            summary = "Delete a comment",
            description = "Deletes a comment. Only the comment's author or an ADMIN can delete. VIEWERs and other MEMBERs cannot delete comments they did not write."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Comment deleted"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not the comment author and not ADMIN"),
            @ApiResponse(responseCode = "404", description = "Comment not found on this task")
    })
    public ResponseEntity<Void> delete(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long projectId,
            @Parameter(description = "Task ID", example = "1") @PathVariable Long taskId,
            @Parameter(description = "Comment ID", example = "1") @PathVariable Long commentId,
            Authentication authentication) {
        commentService.deleteComment(
                orgId, projectId, taskId, commentId, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}
