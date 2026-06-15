# Phase 4 — Organizations
## Complete Interview-Ready Documentation

---

## What Was Built

| File | Layer | Purpose |
|------|-------|---------|
| `repository/OrganizationRepository.java` | Repository | DB access for organizations |
| `repository/OrgMemberRepository.java` | Repository | DB access for memberships + RBAC lookups |
| `dto/request/CreateOrgRequest.java` | DTO | Request body for creating an org |
| `dto/request/InviteMemberRequest.java` | DTO | Request body for inviting a user |
| `dto/response/OrganizationResponse.java` | DTO | Org data returned to client |
| `dto/response/OrgMemberResponse.java` | DTO | Member data returned to client |
| `service/OrganizationService.java` | Service | All business logic + RBAC enforcement |
| `controller/OrganizationController.java` | Controller | 6 HTTP endpoints |

---

## The 6 API Endpoints

| Method | URL | Who can call | What it does |
|--------|-----|-------------|--------------|
| POST | `/api/organizations` | Any authenticated user | Create a new org (caller becomes ADMIN) |
| GET | `/api/organizations/my` | Any authenticated user | List all orgs I belong to |
| GET | `/api/organizations/{id}` | Members only | Get org details + member count |
| GET | `/api/organizations/{id}/members` | Members only | List all members with roles |
| POST | `/api/organizations/{id}/members` | ADMIN only | Invite a user by email |
| DELETE | `/api/organizations/{id}/members/{userId}` | ADMIN only | Remove a member |

---

## Part 1 — OrgMemberRepository (The RBAC Engine)

```java
public interface OrgMemberRepository extends JpaRepository<OrgMember, Long> {
    Optional<OrgMember> findByUserIdAndOrganizationId(Long userId, Long organizationId);
    List<OrgMember> findByOrganizationId(Long organizationId);
    List<OrgMember> findByUserId(Long userId);
    boolean existsByUserIdAndOrganizationId(Long userId, Long organizationId);
    long countByOrganizationId(Long organizationId);
}
```

This repository does the heavy lifting for role-based access control. Every RBAC check in the service calls `findByUserIdAndOrganizationId()` to answer: "Is this user a member of this org, and what is their role?"

All these methods use Spring Data JPA query derivation — no SQL written.

**How query derivation works:**
- `findBy` + `UserId` + `And` + `OrganizationId` → `WHERE user_id = ? AND organization_id = ?`
- `existsBy` → `SELECT COUNT(*) ... > 0`
- `countBy` → `SELECT COUNT(*) ...`
- `findBy` + `OrganizationId` → `WHERE organization_id = ?`

**Interview answer:** "Spring Data JPA parses method names and generates JPQL (Java Persistence Query Language) queries automatically. The method `findByUserIdAndOrganizationId` generates `SELECT om FROM OrgMember om WHERE om.user.id = :userId AND om.organization.id = :orgId`. This eliminates boilerplate repository code."

---

## Part 2 — RBAC Implementation in OrganizationService

RBAC (Role-Based Access Control) is implemented through two private helper methods. Everything flows through them.

### `requireMember(Long orgId, Long userId)`
```java
private OrgMember requireMember(Long orgId, Long userId) {
    return orgMemberRepository.findByUserIdAndOrganizationId(userId, orgId)
        .orElseThrow(() -> new RuntimeException("You are not a member of this organization"));
}
```
Checks if the user is IN the organization at all. If not, throws 400.
Called before any read operation on org data.

### `requireAdmin(Long orgId, Long userId)`
```java
private void requireAdmin(Long orgId, Long userId) {
    OrgMember membership = requireMember(orgId, userId);
    if (membership.getRole() != Role.ADMIN) {
        throw new RuntimeException("Only ADMIN members can perform this action");
    }
}
```
First confirms membership (calls `requireMember`), then checks the role is ADMIN.
Called before any write operation that requires admin (invite, remove).

**This is the essence of RBAC:** every protected operation starts with a role check. If the check fails, the business logic never runs.

**Interview answer:** "Our RBAC is implemented as guard methods in the service layer. `requireAdmin()` calls `requireMember()` first (membership check), then verifies the role. This two-step check means a non-member can't bypass the role check — they fail at membership first. The service layer is the right place for this because RBAC is business logic, not HTTP logic."

---

## Part 3 — Create Organization Flow

```java
public OrganizationResponse createOrganization(CreateOrgRequest request, String email) {
    User currentUser = getUser(email);

    Organization org = Organization.builder()
        .name(request.getName())
        .owner(currentUser)
        .build();
    org = organizationRepository.save(org);

    OrgMember adminMembership = OrgMember.builder()
        .user(currentUser)
        .organization(org)
        .role(Role.ADMIN)
        .build();
    orgMemberRepository.save(adminMembership);

    return mapToOrganizationResponse(org, 1);
}
```

**Two saves happen:** one for the `Organization`, one for the `OrgMember`. The creator becomes ADMIN automatically — no separate step needed.

**Why `@Transactional`?**
Both saves must succeed or both must fail. If the org is saved but creating the OrgMember fails, you'd have an org with no admin — a broken state. `@Transactional` wraps both saves in one database transaction. If anything throws an exception, both are rolled back.

**Interview answer:** "@Transactional ensures atomicity — multiple database operations either all succeed or all fail together. This maps to the 'A' in ACID (Atomicity, Consistency, Isolation, Durability). Without it, a partial failure (org created, membership not) would leave the database in an inconsistent state."

---

## Part 4 — `@Transactional(readOnly = true)`

```java
@Transactional(readOnly = true)
public List<OrgMemberResponse> getMembers(Long orgId, String email) { ... }
```

Used on all read-only methods. This is a performance hint to the database: 
1. The database can skip acquiring write locks
2. Hibernate skips dirty checking (comparing entity state before/after to decide what to UPDATE)
3. In some database configs, reads can be routed to read-replicas

**Why it matters for lazy loading:** The `@Transactional` annotation keeps the JPA session open for the entire method. Without it, accessing a lazy-loaded field (`member.getUser().getName()`) outside a session would throw `LazyInitializationException`. The transaction ensures the session stays alive until the method returns.

**Interview answer:** "readOnly = true is an optimization hint. It tells the JPA provider to skip dirty checking and tells the database we won't be modifying data. This means the session can skip tracking entity state changes, reducing overhead. It also enables read-replica routing in setups that have them."

---

## Part 5 — Invite Member Flow

```java
public OrgMemberResponse inviteMember(Long orgId, InviteMemberRequest request, String email) {
    User currentUser = getUser(email);
    Organization org = getOrg(orgId);
    requireAdmin(orgId, currentUser.getId());      // ← RBAC guard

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
    return mapToOrgMemberResponse(orgMemberRepository.save(newMember));
}
```

**Key design decisions:**

1. **Invite by email, not by userId** — in a real system, you know your colleague's email, not their database ID. The service looks up the user internally.

2. **User must already be registered** — we don't auto-create accounts. If the email doesn't exist, we return 404. (In a real product, you'd send an invitation email with a signup link — that's a future enhancement.)

3. **Duplicate check before insert** — without `existsByUserIdAndOrganizationId()`, re-inviting a user would violate the `UNIQUE(user_id, org_id)` constraint in the database and throw a cryptic SQL error. We check first and return a meaningful message.

---

## Part 6 — Remove Member Protection

```java
public void removeMember(Long orgId, Long targetUserId, String email) {
    User currentUser = getUser(email);
    Organization org = getOrg(orgId);
    requireAdmin(orgId, currentUser.getId());

    if (org.getOwner().getId().equals(targetUserId)) {
        throw new RuntimeException("The organization owner cannot be removed");
    }
    // ...
}
```

**Why protect the owner?** The owner created the org. If they could be removed, the org could end up with no ADMIN at all. Business rule: the owner is permanent. (To transfer ownership, you'd need a separate "transfer ownership" endpoint — not built here.)

**Why `equals()` for ID comparison?** Never use `==` to compare `Long` (or any object). `==` compares object references. Two `Long` objects with value `1` may be different objects in memory. `.equals()` compares the actual numeric value.

---

## Part 7 — mapToOrganizationResponse

```java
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
```

This is called **manual mapping** — converting an entity to a DTO by hand. Alternatives:
- **MapStruct** — annotation-based code generation, generates mapping code at compile time
- **ModelMapper** — reflection-based, maps by field name matching at runtime

For this project, manual mapping is clearest for learning. MapStruct is what large projects use.

**Interview answer:** "Mapping between entities and DTOs keeps your API contract separate from your database schema. If you add a column to the database, your API doesn't automatically expose it. You explicitly decide what goes in the response. We do this manually here; production projects often use MapStruct for compile-time safe mapping."

---

## Part 8 — Controller Pattern

```java
@DeleteMapping("/{id}/members/{userId}")
public ResponseEntity<Void> removeMember(
        @PathVariable Long id,
        @PathVariable Long userId,
        Authentication authentication) {
    organizationService.removeMember(id, userId, authentication.getName());
    return ResponseEntity.noContent().build();
}
```

### `@PathVariable`
Extracts a value from the URL path. `/{id}/members/{userId}` with request `DELETE /api/organizations/3/members/7` gives `id = 3`, `userId = 7`.

### `ResponseEntity<Void>`
For DELETE operations, REST convention is `204 No Content` — success, but no response body. `Void` as the generic type means no body. `ResponseEntity.noContent().build()` creates a 204 response.

### HTTP Status Codes Used
| Status | When | Endpoint |
|--------|------|---------|
| 201 Created | New resource created | POST /organizations, POST /members |
| 200 OK | Data returned | GET endpoints |
| 204 No Content | Action succeeded, nothing to return | DELETE /members |
| 400 Bad Request | Validation fail / duplicate member | All |
| 401 Unauthorized | No token | All (Spring Security) |
| 403 Forbidden | Not a member / not admin | RBAC checks |
| 404 Not Found | Org or user not found | All lookups |

---

## Postman Testing Guide

### Step 1: Register two users
```
POST /api/auth/register
{ "name": "Alice", "email": "alice@example.com", "password": "secret123" }

POST /api/auth/register
{ "name": "Bob", "email": "bob@example.com", "password": "secret123" }
```
Save both tokens.

### Step 2: Alice creates an organization (using Alice's token)
```
POST /api/organizations
Authorization: Bearer <alice-token>
{ "name": "Acme Corp" }
```
Expected: 201 with org id. Alice is automatically ADMIN.

### Step 3: Alice lists her organizations
```
GET /api/organizations/my
Authorization: Bearer <alice-token>
```
Expected: Array with "Acme Corp", memberCount: 1

### Step 4: Alice invites Bob as MEMBER
```
POST /api/organizations/1/members
Authorization: Bearer <alice-token>
{ "email": "bob@example.com", "role": "MEMBER" }
```
Expected: 201 with Bob's membership details

### Step 5: Bob lists members (Bob is now a member)
```
GET /api/organizations/1/members
Authorization: Bearer <bob-token>
```
Expected: Array with Alice (ADMIN) and Bob (MEMBER)

### Step 6: Bob tries to invite someone — should fail (MEMBER cannot invite)
```
POST /api/organizations/1/members
Authorization: Bearer <bob-token>
{ "email": "carol@example.com", "role": "VIEWER" }
```
Expected: 400 "Only ADMIN members can perform this action"

### Step 7: Alice removes Bob
```
DELETE /api/organizations/1/members/2
Authorization: Bearer <alice-token>
```
Expected: 204 No Content

---

## Interview Q&A

### Q: What is RBAC?
Role-Based Access Control — users are assigned roles (ADMIN, MEMBER, VIEWER) and access to operations is determined by role. Instead of checking "is this user Alice?" you check "does this user have the ADMIN role in this organization?" This scales to any number of users.

### Q: Where should RBAC logic live — controller or service?
Service layer. The controller only handles HTTP (parsing requests, returning responses). Business rules like "only admins can invite members" are business logic, not HTTP logic. The service enforces rules regardless of how it's called — from a controller, a scheduled job, or a test.

### Q: What is `@Transactional` and why do we need it?
`@Transactional` wraps the method in a database transaction. All database operations within the method either all commit or all roll back. Used in `createOrganization()` because we do two saves — if the second save fails, the first is rolled back. Without it, you could have orphaned data.

### Q: What is the difference between `@Transactional` and `@Transactional(readOnly = true)`?
Both open a database transaction. `readOnly = true` additionally tells the JPA provider to skip dirty checking (Hibernate won't track entity changes) and tells the database driver to skip write locks. Used on methods that only read — gives a performance benefit.

### Q: What is lazy loading and how do we avoid `LazyInitializationException`?
Lazy loading means JPA only fetches related entities from the database when you first access them. If the JPA session is closed before you access the field, you get `LazyInitializationException`. We prevent this by marking service methods `@Transactional` — the session stays open for the entire method, so all lazy-loaded fields can be accessed inside the method body.

### Q: Why use `Long.equals()` instead of `==` for ID comparison?
`Long` is an object (capital L), not a primitive. `==` compares object references (memory addresses). Two `Long` objects with value `1L` may be different objects, so `==` can return false even when the values are equal. `.equals()` compares the actual numeric values. Always use `.equals()` for object comparison.

### Q: What is the Builder pattern used with Lombok `@Builder`?
Builder pattern creates complex objects step by step. Instead of a constructor with many parameters (error-prone, hard to read), you call `.builder()`, set each field by name, then `.build()`. This is especially useful for objects with many optional fields — you only set what you need. Lombok generates the entire Builder class from the `@Builder` annotation.
