package com.taskflow.service;

import com.taskflow.dto.request.CreateOrgRequest;
import com.taskflow.dto.request.InviteMemberRequest;
import com.taskflow.dto.response.OrgMemberResponse;
import com.taskflow.dto.response.OrganizationResponse;
import com.taskflow.dto.response.UserResponse;
import com.taskflow.entity.OrgMember;
import com.taskflow.entity.Organization;
import com.taskflow.entity.Role;
import com.taskflow.entity.User;
import com.taskflow.exception.ForbiddenException;
import com.taskflow.exception.ResourceNotFoundException;
import com.taskflow.repository.OrgMemberRepository;
import com.taskflow.repository.OrganizationRepository;
import com.taskflow.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final OrgMemberRepository orgMemberRepository;
    private final UserRepository userRepository;

    // ─── Create ──────────────────────────────────────────────────────────────

    @Transactional
    public OrganizationResponse createOrganization(CreateOrgRequest request, String email) {
        User currentUser = getUser(email);

        Organization org = Organization.builder()
                .name(request.getName())
                .owner(currentUser)
                .build();
        org = organizationRepository.save(org);

        // Creator automatically becomes ADMIN
        OrgMember adminMembership = OrgMember.builder()
                .user(currentUser)
                .organization(org)
                .role(Role.ADMIN)
                .build();
        orgMemberRepository.save(adminMembership);

        return mapToOrganizationResponse(org, 1);
    }

    // ─── Read ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<OrganizationResponse> getMyOrganizations(String email) {
        User currentUser = getUser(email);
        return orgMemberRepository.findByUserId(currentUser.getId()).stream()
                .map(membership -> {
                    long count = orgMemberRepository.countByOrganizationId(
                            membership.getOrganization().getId());
                    return mapToOrganizationResponse(membership.getOrganization(), (int) count);
                })
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public OrganizationResponse getOrganizationById(Long orgId, String email) {
        User currentUser = getUser(email);
        Organization org = getOrg(orgId);
        requireMember(orgId, currentUser.getId());
        long count = orgMemberRepository.countByOrganizationId(orgId);
        return mapToOrganizationResponse(org, (int) count);
    }

    @Transactional(readOnly = true)
    public List<OrgMemberResponse> getMembers(Long orgId, String email) {
        User currentUser = getUser(email);
        getOrg(orgId);
        requireMember(orgId, currentUser.getId());
        return orgMemberRepository.findByOrganizationId(orgId).stream()
                .map(this::mapToOrgMemberResponse)
                .collect(Collectors.toList());
    }

    // ─── Invite ───────────────────────────────────────────────────────────────

    @Transactional
    public OrgMemberResponse inviteMember(Long orgId, InviteMemberRequest request, String email) {
        User currentUser = getUser(email);
        Organization org = getOrg(orgId);
        requireAdmin(orgId, currentUser.getId());

        User userToInvite = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No registered user found with email: " + request.getEmail()));

        if (orgMemberRepository.existsByUserIdAndOrganizationId(userToInvite.getId(), orgId)) {
            throw new RuntimeException("User is already a member of this organization");
        }

        OrgMember newMember = OrgMember.builder()
                .user(userToInvite)
                .organization(org)
                .role(request.getRole())
                .build();
        newMember = orgMemberRepository.save(newMember);

        return mapToOrgMemberResponse(newMember);
    }

    // ─── Remove ───────────────────────────────────────────────────────────────

    @Transactional
    public void removeMember(Long orgId, Long targetUserId, String email) {
        User currentUser = getUser(email);
        Organization org = getOrg(orgId);
        requireAdmin(orgId, currentUser.getId());

        if (org.getOwner().getId().equals(targetUserId)) {
            throw new RuntimeException("The organization owner cannot be removed");
        }

        OrgMember memberToRemove = orgMemberRepository
                .findByUserIdAndOrganizationId(targetUserId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found in this organization"));

        orgMemberRepository.delete(memberToRemove);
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

    private OrgMember requireMember(Long orgId, Long userId) {
        return orgMemberRepository.findByUserIdAndOrganizationId(userId, orgId)
                .orElseThrow(() -> new ForbiddenException("You are not a member of this organization"));
    }

    private void requireAdmin(Long orgId, Long userId) {
        OrgMember membership = requireMember(orgId, userId);
        if (membership.getRole() != Role.ADMIN) {
            throw new ForbiddenException("Only ADMIN members can perform this action");
        }
    }

    private OrganizationResponse mapToOrganizationResponse(Organization org, int memberCount) {
        return OrganizationResponse.builder()
                .id(org.getId())
                .name(org.getName())
                .owner(UserResponse.builder()
                        .id(org.getOwner().getId())
                        .name(org.getOwner().getName())
                        .email(org.getOwner().getEmail())
                        .createdAt(org.getOwner().getCreatedAt())
                        .build())
                .createdAt(org.getCreatedAt())
                .memberCount(memberCount)
                .build();
    }

    private OrgMemberResponse mapToOrgMemberResponse(OrgMember member) {
        return OrgMemberResponse.builder()
                .id(member.getId())
                .userId(member.getUser().getId())
                .userName(member.getUser().getName())
                .userEmail(member.getUser().getEmail())
                .role(member.getRole())
                .build();
    }
}
