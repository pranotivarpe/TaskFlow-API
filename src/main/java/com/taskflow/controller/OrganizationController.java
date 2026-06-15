package com.taskflow.controller;

import com.taskflow.dto.request.CreateOrgRequest;
import com.taskflow.dto.request.InviteMemberRequest;
import com.taskflow.dto.response.OrgMemberResponse;
import com.taskflow.dto.response.OrganizationResponse;
import com.taskflow.service.OrganizationService;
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
@RequestMapping("/api/organizations")
@RequiredArgsConstructor
@Tag(name = "Organizations", description = "Create and manage organizations. Creator is automatically set as ADMIN.")
public class OrganizationController {

    private final OrganizationService organizationService;

    @PostMapping
    @Operation(
            summary = "Create an organization",
            description = "Creates a new organization. The authenticated user becomes the owner and is automatically added as ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Organization created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Not authenticated")
    })
    public ResponseEntity<OrganizationResponse> create(
            @Valid @RequestBody CreateOrgRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(organizationService.createOrganization(request, authentication.getName()));
    }

    @GetMapping("/my")
    @Operation(
            summary = "List my organizations",
            description = "Returns all organizations the authenticated user is a member of (any role)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "List returned (empty array if none)"),
            @ApiResponse(responseCode = "401", description = "Not authenticated")
    })
    public ResponseEntity<List<OrganizationResponse>> getMyOrganizations(Authentication authentication) {
        return ResponseEntity.ok(organizationService.getMyOrganizations(authentication.getName()));
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Get an organization by ID",
            description = "Returns organization details. Caller must be a member (any role)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Organization returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a member of this organization"),
            @ApiResponse(responseCode = "404", description = "Organization not found")
    })
    public ResponseEntity<OrganizationResponse> getById(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long id,
            Authentication authentication) {
        return ResponseEntity.ok(organizationService.getOrganizationById(id, authentication.getName()));
    }

    @GetMapping("/{id}/members")
    @Operation(
            summary = "List organization members",
            description = "Returns all members and their roles. Caller must be a member (any role)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Member list returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a member of this organization"),
            @ApiResponse(responseCode = "404", description = "Organization not found")
    })
    public ResponseEntity<List<OrgMemberResponse>> getMembers(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long id,
            Authentication authentication) {
        return ResponseEntity.ok(organizationService.getMembers(id, authentication.getName()));
    }

    @PostMapping("/{id}/members")
    @Operation(
            summary = "Invite a user to the organization",
            description = "Adds an existing registered user to this organization with the specified role. Caller must be ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Member added"),
            @ApiResponse(responseCode = "400", description = "User already a member, or validation error"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Only ADMIN can invite members"),
            @ApiResponse(responseCode = "404", description = "Organization or user not found")
    })
    public ResponseEntity<OrgMemberResponse> inviteMember(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long id,
            @Valid @RequestBody InviteMemberRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(organizationService.inviteMember(id, request, authentication.getName()));
    }

    @DeleteMapping("/{id}/members/{userId}")
    @Operation(
            summary = "Remove a member from the organization",
            description = "Removes a member. The organization owner cannot be removed. Caller must be ADMIN."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Member removed"),
            @ApiResponse(responseCode = "400", description = "Cannot remove the organization owner"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Only ADMIN can remove members"),
            @ApiResponse(responseCode = "404", description = "Member or organization not found")
    })
    public ResponseEntity<Void> removeMember(
            @Parameter(description = "Organization ID", example = "1") @PathVariable Long id,
            @Parameter(description = "User ID to remove", example = "2") @PathVariable Long userId,
            Authentication authentication) {
        organizationService.removeMember(id, userId, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}
