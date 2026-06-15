package com.taskflow.service;

import com.taskflow.dto.request.CreateProjectRequest;
import com.taskflow.dto.request.UpdateProjectRequest;
import com.taskflow.dto.response.ProjectResponse;
import com.taskflow.dto.response.UserResponse;
import com.taskflow.entity.OrgMember;
import com.taskflow.entity.Organization;
import com.taskflow.entity.Project;
import com.taskflow.entity.Role;
import com.taskflow.entity.User;
import com.taskflow.exception.ForbiddenException;
import com.taskflow.exception.ResourceNotFoundException;
import com.taskflow.repository.OrgMemberRepository;
import com.taskflow.repository.OrganizationRepository;
import com.taskflow.repository.ProjectRepository;
import com.taskflow.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final OrganizationRepository organizationRepository;
    private final OrgMemberRepository orgMemberRepository;
    private final UserRepository userRepository;

    // ─── Create ──────────────────────────────────────────────────────────────

    @Transactional
    public ProjectResponse createProject(Long orgId, CreateProjectRequest request, String email) {
        User currentUser = getUser(email);
        Organization org = getOrg(orgId);
        requireWriteAccess(orgId, currentUser.getId());

        Project project = Project.builder()
                .name(request.getName())
                .description(request.getDescription())
                .organization(org)
                .createdBy(currentUser)
                .build();

        return mapToResponse(projectRepository.save(project));
    }

    // ─── Read ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ProjectResponse> getProjects(Long orgId, String email) {
        User currentUser = getUser(email);
        getOrg(orgId);
        requireMember(orgId, currentUser.getId());

        return projectRepository.findByOrganizationId(orgId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ProjectResponse getProject(Long orgId, Long projectId, String email) {
        User currentUser = getUser(email);
        requireMember(orgId, currentUser.getId());

        return mapToResponse(getProjectInOrg(projectId, orgId));
    }

    // ─── Update ───────────────────────────────────────────────────────────────

    @Transactional
    public ProjectResponse updateProject(Long orgId, Long projectId,
                                         UpdateProjectRequest request, String email) {
        User currentUser = getUser(email);
        requireWriteAccess(orgId, currentUser.getId());

        Project project = getProjectInOrg(projectId, orgId);
        project.setName(request.getName());
        project.setDescription(request.getDescription());

        return mapToResponse(projectRepository.save(project));
    }

    // ─── Delete ───────────────────────────────────────────────────────────────

    @Transactional
    public void deleteProject(Long orgId, Long projectId, String email) {
        User currentUser = getUser(email);
        requireAdmin(orgId, currentUser.getId());

        Project project = getProjectInOrg(projectId, orgId);
        projectRepository.delete(project);
    }

    // ─── Private helpers ─────────────────────────────────────────────────────

    private User getUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Organization getOrg(Long orgId) {
        return organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization", orgId));
    }

    private Project getProjectInOrg(Long projectId, Long orgId) {
        return projectRepository.findByIdAndOrganizationId(projectId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Project", projectId));
    }

    private OrgMember requireMember(Long orgId, Long userId) {
        return orgMemberRepository.findByUserIdAndOrganizationId(userId, orgId)
                .orElseThrow(() -> new ForbiddenException("You are not a member of this organization"));
    }

    private void requireWriteAccess(Long orgId, Long userId) {
        OrgMember member = requireMember(orgId, userId);
        if (member.getRole() == Role.VIEWER) {
            throw new ForbiddenException("VIEWERs cannot create or modify projects");
        }
    }

    private void requireAdmin(Long orgId, Long userId) {
        OrgMember member = requireMember(orgId, userId);
        if (member.getRole() != Role.ADMIN) {
            throw new ForbiddenException("Only ADMIN members can delete projects");
        }
    }

    private ProjectResponse mapToResponse(Project project) {
        return ProjectResponse.builder()
                .id(project.getId())
                .name(project.getName())
                .description(project.getDescription())
                .organizationId(project.getOrganization().getId())
                .createdBy(UserResponse.builder()
                        .id(project.getCreatedBy().getId())
                        .name(project.getCreatedBy().getName())
                        .email(project.getCreatedBy().getEmail())
                        .createdAt(project.getCreatedBy().getCreatedAt())
                        .build())
                .createdAt(project.getCreatedAt())
                .build();
    }
}
