package com.taskflow.dto.response;

import com.taskflow.entity.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgMemberResponse {

    private Long id;
    private Long userId;
    private String userName;
    private String userEmail;
    private Role role;
}
