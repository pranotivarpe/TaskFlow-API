# Phase 5 — Projects
## Complete Interview-Ready Documentation

---

## What Was Built

| File | Layer | Purpose |
|------|-------|---------|
| `repository/ProjectRepository.java` | Repository | DB queries for projects |
| `dto/request/CreateProjectRequest.java` | DTO | Request body for creating a project |
| `dto/request/UpdateProjectRequest.java` | DTO | Request body for updating a project |
| `dto/response/ProjectResponse.java` | DTO | Project data returned to client |
| `service/ProjectService.java` | Service | CRUD + RBAC logic |
| `controller/ProjectController.java` | Controller | 5 HTTP endpoints |

---

## The 5 API Endpoints

| Method | URL | Who can call | What it does |
|--------|-----|-------------|--------------|
| POST | `/api/organizations/{orgId}/projects` | ADMIN, MEMBER | Create a project in an org |
| GET | `/api/organizations/{orgId}/projects` | Any member | List all projects in an org |
| GET | `/api/organizations/{orgId}/projects/{id}` | Any member | Get one project by ID |
| PUT | `/api/organizations/{orgId}/projects/{id}` | ADMIN, MEMBER | Update name/description |
| DELETE | `/api/organizations/{orgId}/projects/{id}` | ADMIN only | Delete a project |

---

## Part 1 — Nested URL Design

```
/api/organizations/{orgId}/projects
/api/organizations/{orgId}/projects/{id}
```

Projects are **nested under organizations** in the URL. This is called a **nested resource** or **sub-resource** pattern in REST design.

**Why not just `/api/projects/{id}`?**

A project only exists inside an organization. The URL structure communicates that relationship. More importantly, it enforces security — before accessing a project, the system always knows which org it belongs to. The `orgId` in the URL lets us verify the user is a member of that org before touching the project.

`findByIdAndOrganizationId(projectId, orgId)` uses both the project ID and org ID in the WHERE clause. This means even if a user guesses a project ID from another org, the query returns empty and they get a 404 — the project is invisible to them.

**Interview answer:** "Nested resource URLs express ownership. `/api/organizations/3/projects/7` means 'project 7 that belongs to organization 3.' This design makes authorization natural — every operation on a project automatically tells us which org to check membership in. Without nesting, you'd need to look up the project first to find its org, then check membership — an extra query and more complex code."

---

## Part 2 — ProjectRepository

```java
List<Project> findByOrganizationId(Long orgId);
Optional<Project> findByIdAndOrganizationId(Long id, Long orgId);
```

### `findByOrganizationId`
Generated SQL: `SELECT * FROM projects WHERE org_id = ?`
Used to list all projects within an organization.

### `findByIdAndOrganizationId`
Generated SQL: `SELECT * FROM projects WHERE id = ? AND org_id = ?`

This is a **security-critical query**. It ensures a project can only be found if it belongs to the specified org. If you only queried `findById(projectId)`, a user who guessed a valid project ID in another org would see that project. By requiring both `id` AND `org_id` to match, you get 404 if the project doesn't belong to that org.

---

## Part 3 — RBAC: Three Tiers in Practice

Phase 5 has the first example of the full three-tier RBAC:

| Role | Can List/Get | Can Create/Update | Can Delete |
|------|-------------|-------------------|------------|
| VIEWER | ✅ | ❌ | ❌ |
| MEMBER | ✅ | ✅ | ❌ |
| ADMIN | ✅ | ✅ | ✅ |

### `requireMember()` — for reads
```java
private OrgMember requireMember(Long orgId, Long userId) {
    return orgMemberRepository.findByUserIdAndOrganizationId(userId, orgId)
        .orElseThrow(() -> new RuntimeException("You are not a member of this organization"));
}
```
Any membership (VIEWER, MEMBER, ADMIN) passes. Used for GET endpoints.

### `requireWriteAccess()` — for create and update
```java
private void requireWriteAccess(Long orgId, Long userId) {
    OrgMember member = requireMember(orgId, userId);
    if (member.getRole() == Role.VIEWER) {
        throw new RuntimeException("VIEWERs cannot create or modify projects");
    }
}
```
Blocks VIEWERs. MEMBER and ADMIN pass. Used for POST and PUT.

### `requireAdmin()` — for delete
```java
private void requireAdmin(Long orgId, Long userId) {
    OrgMember member = requireMember(orgId, userId);
    if (member.getRole() != Role.ADMIN) {
        throw new RuntimeException("Only ADMIN members can delete projects");
    }
}
```
Only ADMIN passes. Used for DELETE.

**Interview answer:** "We have three RBAC guard methods, each mapping to a permission level. Read operations use `requireMember()` — any member can view. Write operations use `requireWriteAccess()` — VIEWERs are read-only. Destructive operations use `requireAdmin()` — only admins can delete. Every service method starts with the appropriate guard — if the check fails, the business logic never runs."

---

## Part 4 — Update Pattern

```java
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
```

**How update works in JPA:**
1. `getProjectInOrg()` loads the entity into the JPA session (it becomes a **managed entity**)
2. `project.setName(...)` modifies the managed entity in memory
3. `projectRepository.save(project)` generates an `UPDATE` SQL statement with only the changed fields

Because the entity is managed (tracked by Hibernate), calling `save()` generates an UPDATE, not an INSERT. Hibernate compares the current state with the original state (dirty checking) and generates the minimal SQL.

---

## Part 5 — Controller Pattern: Nested Path Variables

```java
@RestController
@RequestMapping("/api/organizations/{orgId}/projects")
public class ProjectController {

    @GetMapping("/{id}")
    public ResponseEntity<ProjectResponse> getById(
            @PathVariable Long orgId,
            @PathVariable Long id,
            Authentication authentication) { ... }
}
```

The base mapping is `/api/organizations/{orgId}/projects`. The method adds `/{id}`. So the full path is `/api/organizations/{orgId}/projects/{id}`.

Both `orgId` and `id` are extracted as `@PathVariable`. Spring MVC matches them by name from the URL template.

---

## Postman Testing Guide

**Assumption:** You have Alice's token (ADMIN of org id 1) from Phase 4.

### Create a project
```
POST http://localhost:8080/api/organizations/1/projects
Authorization: Bearer <alice-token>
{
  "name": "Website Redesign",
  "description": "Redesigning the company website"
}
```
Expected: `201 Created` with project id

### List all projects in the org
```
GET http://localhost:8080/api/organizations/1/projects
Authorization: Bearer <alice-token>
```
Expected: `200 OK` — array of projects

### Get one project
```
GET http://localhost:8080/api/organizations/1/projects/1
Authorization: Bearer <alice-token>
```
Expected: `200 OK` with project details

### Update a project
```
PUT http://localhost:8080/api/organizations/1/projects/1
Authorization: Bearer <alice-token>
{
  "name": "Website Redesign v2",
  "description": "Updated scope"
}
```
Expected: `200 OK` with updated project

### Delete a project (ADMIN only)
```
DELETE http://localhost:8080/api/organizations/1/projects/1
Authorization: Bearer <alice-token>
```
Expected: `204 No Content`

### VIEWER tries to create — should fail
```
POST http://localhost:8080/api/organizations/1/projects
Authorization: Bearer <viewer-token>
{ "name": "New Project" }
```
Expected: `400 Bad Request` — "VIEWERs cannot create or modify projects"

---

## Interview Q&A

### Q: Why are projects nested under organizations in the URL?
Nesting communicates ownership and enables natural authorization. The URL `/api/organizations/3/projects/7` encodes both the resource and its parent. Every operation automatically has the org context, so membership checks are always possible without an extra database lookup.

### Q: How does JPA know to UPDATE instead of INSERT when you call `save()`?
Spring Data JPA's `save()` checks if the entity has a non-null ID. If the ID is set (meaning it was loaded from the database), it calls `merge()` → Hibernate generates an UPDATE. If the ID is null (new entity), it calls `persist()` → Hibernate generates an INSERT. `@GeneratedValue` ensures new entities start with null ID.

### Q: What is dirty checking in Hibernate?
When Hibernate loads an entity from the database, it takes a snapshot of its initial state. At the end of the transaction, Hibernate compares the current state with the snapshot. If any fields changed, it automatically generates an UPDATE SQL for only those fields. You don't need to explicitly call save() in some cases — but we call it explicitly for clarity.

### Q: What is the difference between `@PutMapping` and `@PatchMapping`?
`PUT` replaces the entire resource — you must send all fields. `PATCH` partially updates — you only send fields you want to change. We use `PUT` because our `UpdateProjectRequest` always updates both `name` and `description`. For partial updates (optional fields), `PATCH` with null-checking is more appropriate.

### Q: Why use `findByIdAndOrganizationId` instead of just `findById`?
Security. A project belongs to a specific org. If we only used `findById(projectId)`, a user with access to one org could guess project IDs from other orgs and access them. `findByIdAndOrganizationId` ensures the project exists AND belongs to the org specified in the URL — if not, 404. This prevents unauthorized cross-org data access.
