package com.taskflow.repository;

import com.taskflow.entity.OrgMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OrgMemberRepository extends JpaRepository<OrgMember, Long> {

    Optional<OrgMember> findByUserIdAndOrganizationId(Long userId, Long organizationId);

    List<OrgMember> findByOrganizationId(Long organizationId);

    List<OrgMember> findByUserId(Long userId);

    boolean existsByUserIdAndOrganizationId(Long userId, Long organizationId);

    long countByOrganizationId(Long organizationId);
}
