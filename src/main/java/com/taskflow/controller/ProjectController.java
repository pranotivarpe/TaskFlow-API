package com.taskflow.controller;

import com.taskflow.dto.request.CreateProjectRequest;
import com.taskflow.dto.request.UpdateProjectRequest;
import com.taskflow.dto.response.ProjectResponse;
import com.taskflow.service.ProjectService;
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
@RequestMapping("/api/organizations/{orgId}/projects")
@RequiredArgsConstructor
@Tag(name = "Projects", description = "Manage projects within an organization. Projects are scoped to their organization.")
public class ProjectController {

    private final ProjectService projectService;

    @PostMapping
    @Operation(
            summary = "Create a project",
            description = "Creates a project inside the specified organization. Caller must be MEMBER or ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Project created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a member, or caller is VIEWER")
    })
    public ResponseEntity<ProjectResponse> create(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Valid @RequestBody CreateProjectRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(projectService.createProject(orgId, request, authentication.getName()));
    }

    @GetMapping
    @Operation(
            summary = "List all projects in an organization",
            description = "Returns all projects belonging to the organization. Caller must be a member (any role)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Project list returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a member of this organization")
    })
    public ResponseEntity<List<ProjectResponse>> list(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            Authentication authentication) {
        return ResponseEntity.ok(projectService.getProjects(orgId, authentication.getName()));
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Get a project by ID",
            description = "Returns a single project. Project must belong to the specified organization."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Project returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a member of this organization"),
            @ApiResponse(responseCode = "404", description = "Project not found in this organization")
    })
    public ResponseEntity<ProjectResponse> getById(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long id,
            Authentication authentication) {
        return ResponseEntity.ok(projectService.getProject(orgId, id, authentication.getName()));
    }

    @PutMapping("/{id}")
    @Operation(
            summary = "Update a project",
            description = "Updates the project name and description. Caller must be MEMBER or ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Project updated"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Caller is VIEWER"),
            @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public ResponseEntity<ProjectResponse> update(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long id,
            @Valid @RequestBody UpdateProjectRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(projectService.updateProject(orgId, id, request, authentication.getName()));
    }

    @DeleteMapping("/{id}")
    @Operation(
            summary = "Delete a project",
            description = "Permanently deletes the project and all its tasks. Caller must be ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Project deleted"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Only ADMIN can delete projects"),
            @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public ResponseEntity<Void> delete(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long orgId,
            @Parameter(description = "Project ID", example = "1") @PathVariable Long id,
            Authentication authentication) {
        projectService.deleteProject(orgId, id, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}
