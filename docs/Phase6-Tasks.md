# Phase 6 — Tasks
## Complete Interview-Ready Documentation

---

## What Was Built

| File | Layer | Purpose |
|------|-------|---------|
| `repository/TaskRepository.java` | Repository | DB queries for tasks |
| `dto/request/CreateTaskRequest.java` | DTO | Request body to create a task |
| `dto/request/UpdateTaskRequest.java` | DTO | Request body to update a task |
| `dto/response/TaskResponse.java` | DTO | Task data returned to client |
| `service/TaskService.java` | Service | CRUD + filtering + RBAC logic |
| `controller/TaskController.java` | Controller | 5 HTTP endpoints |

---

## The 5 API Endpoints

| Method | URL | RBAC | What it does |
|--------|-----|------|--------------|
| POST | `/api/organizations/{orgId}/projects/{projectId}/tasks` | MEMBER, ADMIN | Create a task |
| GET | `/api/organizations/{orgId}/projects/{projectId}/tasks` | Any member | List tasks (with optional filters) |
| GET | `/api/organizations/{orgId}/projects/{projectId}/tasks/{id}` | Any member | Get one task |
| PUT | `/api/organizations/{orgId}/projects/{projectId}/tasks/{id}` | MEMBER, ADMIN | Full update |
| DELETE | `/api/organizations/{orgId}/projects/{projectId}/tasks/{id}` | ADMIN only | Delete task |

---

## Part 1 — Deeply Nested URL Design

```
/api/organizations/{orgId}/projects/{projectId}/tasks
/api/organizations/{orgId}/projects/{projectId}/tasks/{id}
```

Tasks are nested two levels deep: `organization → project → task`.

**Why nest so deep?**

Every level in the URL adds a scope check. To access a task, you must:
1. Be a member of the organization (`orgId`)
2. The project must belong to that organization (`projectId`)
3. The task must belong to that project (`id`)

The URL structure prevents cross-project task access. `findByIdAndProjectId(taskId, projectId)` ensures a task can only be found in its own project — guessing another task's ID from a different project returns 404.

**Node.js analogy:** In Express you'd write `router.get('/orgs/:orgId/projects/:projectId/tasks/:id', ...)`. Spring's `@RequestMapping` + `@GetMapping("/{id}")` compose the same way — the class-level mapping is the base, the method-level mapping appends to it.

**Interview answer:** "Deeply nested resources communicate data ownership at the API level. Each segment of the URL becomes an authorization scope. The URL `/api/organizations/3/projects/7/tasks/42` tells you task 42 must be in project 7 which must be in organization 3. All three scopes are checked in sequence — a user can't reach task 42 unless they're a member of organization 3."

---

## Part 2 — TaskRepository

```java
List<Task> findByProjectIdOrderByCreatedAtDesc(Long projectId);
Optional<Task> findByIdAndProjectId(Long id, Long projectId);
```

### `findByProjectIdOrderByCreatedAtDesc`

Generated SQL:
```sql
SELECT * FROM tasks WHERE project_id = ? ORDER BY created_at DESC
```

Spring Data parses the method name into:
- `findBy` → SELECT WHERE
- `ProjectId` → `project_id = ?`
- `OrderBy` → ORDER BY
- `CreatedAt` → `created_at`
- `Desc` → DESC

This returns all tasks for a project sorted newest-first — a sensible default for task lists.

### `findByIdAndProjectId`

Generated SQL:
```sql
SELECT * FROM tasks WHERE id = ? AND project_id = ?
```

Security-critical query. Prevents cross-project task access. Even if a user knows a task ID from project 5, calling `findByIdAndProjectId(taskId, projectId=7)` returns empty because the task doesn't belong to project 7.

**Why only 2 repository methods?**

Filtering by status/priority/assignee is handled in the service layer using Java Streams. Loading all tasks for a project then filtering in memory is fine for development and small datasets. In production, you'd use JPA Specifications (see Part 7).

**Interview answer:** "Repository methods only do what the database is good at — efficient indexed lookups. Dynamic multi-filter queries with nullable parameters are hard to express cleanly in JPQL and can cause type-inference issues in Hibernate 6. Service-layer stream filtering is simpler and easier to test. The migration to JPA Specifications is a targeted improvement, not a rewrite."

---

## Part 3 — DTOs Explained

### CreateTaskRequest

```java
@NotBlank(message = "Title is required")
private String title;

private String description;    // optional
private Priority priority;     // optional — @PrePersist sets MEDIUM
private TaskStatus status;     // optional — @PrePersist sets TODO
private LocalDate dueDate;     // optional
private Long assignedToId;     // optional — null means unassigned
```

`priority` and `status` are optional on create. When null, `@PrePersist` in `Task.java` sets the defaults:
```java
@PrePersist
protected void onCreate() {
    if (status == null) status = TaskStatus.TODO;
    if (priority == null) priority = Priority.MEDIUM;
}
```

This means the database always has a value, but the client doesn't need to send one.

### UpdateTaskRequest

Identical fields, same validation. On update, `priority` and `status` can be explicitly changed. Sending `null` for `assignedToId` unassigns the task.

### TaskResponse

```java
private Long id;
private String title;
private String description;
private Priority priority;
private TaskStatus status;
private LocalDate dueDate;
private Long projectId;
private UserResponse assignedTo;   // null when unassigned
private UserResponse createdBy;    // always set
private LocalDateTime createdAt;
private LocalDateTime updatedAt;
```

`assignedTo` can be null — the API consumer must handle this. `createdBy` is always present.

**Why embed UserResponse instead of just userId?**

A task list view typically shows the assignee's name. If we returned only `assignedToId: 7`, the client would need to make a second request for each task to get the name — N+1 on the frontend. Embedding the user object (id, name, email) makes the task response self-contained.

---

## Part 4 — Service Layer: Filtering

```java
return taskRepository.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
    .filter(t -> status == null || t.getStatus() == status)
    .filter(t -> priority == null || t.getPriority() == priority)
    .filter(t -> assigneeId == null
            || (t.getAssignedTo() != null && t.getAssignedTo().getId().equals(assigneeId)))
    .map(this::mapToResponse)
    .collect(Collectors.toList());
```

### How each filter works

**`status == null || t.getStatus() == status`**
If the caller didn't send a status filter (`?status=TODO`), `status` is null and this condition is always true — all tasks pass. If they did send a status, only tasks with that status pass.

**`priority == null || t.getPriority() == priority`**
Same pattern — null means "no filter applied."

**`assigneeId == null || (t.getAssignedTo() != null && t.getAssignedTo().getId().equals(assigneeId))`**
Two levels of null safety:
1. If no `assignedTo` filter was requested, skip the check.
2. If an `assignedTo` filter was requested, the task's assignedTo must be non-null AND its ID must match.

This correctly handles unassigned tasks — a task with `assignedTo = null` won't match an assignee filter (as expected).

**Node.js analogy:**
```javascript
// Node.js equivalent
const filtered = tasks
  .filter(t => !status || t.status === status)
  .filter(t => !priority || t.priority === priority)
  .filter(t => !assigneeId || (t.assignedTo && t.assignedTo.id === assigneeId));
```
The logic is identical. Java's `.stream().filter()` chains work exactly like JavaScript's `.filter()` chains.

**Interview answer:** "We fetch all tasks for the project in one DB call, then apply optional filters using Java Streams. Each filter has a null-guard — if the filter parameter is null, the filter is a no-op. This approach keeps the repository simple and the filtering logic testable with plain Java, no database needed. For large task sets, this would move to JPA Specifications."

---

## Part 5 — Assignee Validation

```java
private User resolveAssignee(Long assignedToId, Long orgId) {
    if (assignedToId == null) return null;
    if (!orgMemberRepository.existsByUserIdAndOrganizationId(assignedToId, orgId)) {
        throw new RuntimeException("Assignee is not a member of this organization");
    }
    return userRepository.findById(assignedToId)
            .orElseThrow(() -> new ResourceNotFoundException("User", assignedToId));
}
```

**Why validate org membership before assigning?**

Without this check, you could assign a task to any user in the system — even users from completely different organizations. This would leak user IDs across org boundaries. The check ensures you can only assign tasks to people who are already members of your organization.

**The two-step check:**
1. `existsByUserIdAndOrganizationId` — membership check (fast boolean query)
2. `userRepository.findById` — load the actual user entity

This design separates the authorization concern from the data loading concern.

---

## Part 6 — RBAC Summary

Same three-tier pattern used in Phase 4 and 5, now applied to tasks:

| Operation | Guard Method | Who Passes |
|-----------|-------------|------------|
| List/Get task | `requireMember()` | VIEWER, MEMBER, ADMIN |
| Create/Update task | `requireWriteAccess()` | MEMBER, ADMIN |
| Delete task | `requireAdmin()` | ADMIN only |

**Unassign by sending null:**
```json
PUT /api/.../tasks/1
{
  "title": "Fix login bug",
  "assignedToId": null
}
```
`task.setAssignedTo(null)` → Hibernate updates the `assigned_to` column to NULL. Sending null explicitly unassigns the task. This is the standard REST pattern for clearing optional fields in a PUT request.

---

## Part 7 — Advanced: JPA Specifications (Interview Bonus)

The stream-based filtering approach works well for small datasets. For production with large task counts, JPA Specifications provide database-side filtering:

```java
// What you would add to TaskRepository
public interface TaskRepository extends JpaRepository<Task, Long>,
        JpaSpecificationExecutor<Task> { }

// A Specification is a typed predicate
public static Specification<Task> hasStatus(TaskStatus status) {
    return (root, query, cb) ->
        status == null ? null : cb.equal(root.get("status"), status);
}

public static Specification<Task> hasPriority(Priority priority) {
    return (root, query, cb) ->
        priority == null ? null : cb.equal(root.get("priority"), priority);
}

// In service:
Specification<Task> spec = Specification
    .where(hasStatus(status))
    .and(hasPriority(priority));
List<Task> tasks = taskRepository.findAll(spec);
```

Generated SQL would be:
```sql
SELECT * FROM tasks WHERE status = 'TODO' AND priority = 'HIGH'
```

Only non-null filters are included in the WHERE clause — the filtering happens in the database, not in memory.

**Interview answer:** "JPA Specifications implement the Specification pattern (a design pattern by Eric Evans). Each Specification is a function that takes the JPA criteria builder and returns a Predicate. Null Specifications are ignored. This pattern is open/closed — adding a new filter means adding a new Specification method, not modifying existing ones."

---

## Part 8 — @RequestParam for Optional Query Parameters

```java
@GetMapping
public ResponseEntity<List<TaskResponse>> list(
        @PathVariable Long orgId,
        @PathVariable Long projectId,
        @RequestParam(required = false) TaskStatus status,
        @RequestParam(required = false) Priority priority,
        @RequestParam(required = false) Long assignedTo,
        Authentication authentication) { ... }
```

`@RequestParam(required = false)` makes query parameters optional. If not sent, Spring injects `null`.

Spring automatically converts string query params to enums:
- `?status=TODO` → `TaskStatus.TODO`
- `?priority=HIGH` → `Priority.HIGH`

If an invalid enum value is sent (e.g., `?status=INVALID`), Spring throws `MethodArgumentTypeMismatchException` — a 400 error that explains the valid values.

**Node.js analogy:**
```javascript
// Express equivalent
router.get('/tasks', (req, res) => {
  const { status, priority, assignedTo } = req.query; // undefined if not sent
});
```
`@RequestParam(required = false)` is `req.query.status` — both are undefined/null when absent.

---

## Swagger Testing Guide

Start the app: run `TaskflowApiApplication`. Open `http://localhost:8080/swagger-ui.html`.

**Step 1 — Register and log in**
```
POST /api/auth/register  →  { "name": "Alice", "email": "alice@test.com", "password": "alice123" }
POST /api/auth/login     →  copy the "token" field
```

**Step 2 — Authorize in Swagger**
Click the lock icon (🔒) in the top right → paste the token → Authorize.

**Step 3 — Create an organization**
```
POST /api/organizations
{ "name": "My Company" }
```
Copy the org `id` (e.g., `1`).

**Step 4 — Create a project**
```
POST /api/organizations/1/projects
{ "name": "Website Redesign" }
```
Copy the project `id` (e.g., `1`).

**Step 5 — Create a task (no filters)**
```
POST /api/organizations/1/projects/1/tasks
{
  "title": "Fix login page bug",
  "description": "Users can't log in on mobile",
  "priority": "HIGH"
}
```
Expected: `201 Created` — status defaults to `TODO`, priority is `HIGH`.

**Step 6 — Create another task**
```
POST /api/organizations/1/projects/1/tasks
{
  "title": "Write unit tests",
  "priority": "MEDIUM",
  "status": "IN_PROGRESS"
}
```

**Step 7 — List all tasks**
```
GET /api/organizations/1/projects/1/tasks
```
Expected: both tasks, newest first.

**Step 8 — Filter by status**
```
GET /api/organizations/1/projects/1/tasks?status=TODO
```
Expected: only the first task.

**Step 9 — Filter by priority**
```
GET /api/organizations/1/projects/1/tasks?priority=HIGH
```
Expected: only the high-priority task.

**Step 10 — Update a task (change status)**
```
PUT /api/organizations/1/projects/1/tasks/1
{
  "title": "Fix login page bug",
  "priority": "HIGH",
  "status": "IN_PROGRESS"
}
```
Expected: `200 OK` with `status: "IN_PROGRESS"`.

**Step 11 — Assign to a user**
```
PUT /api/organizations/1/projects/1/tasks/1
{
  "title": "Fix login page bug",
  "priority": "HIGH",
  "status": "IN_PROGRESS",
  "assignedToId": 1
}
```
Expected: `200 OK` — `assignedTo` object now contains Alice's details.

**Step 12 — Unassign a task**
```
PUT /api/organizations/1/projects/1/tasks/1
{
  "title": "Fix login page bug",
  "priority": "HIGH",
  "status": "IN_PROGRESS",
  "assignedToId": null
}
```
Expected: `200 OK` — `assignedTo` is now `null`.

**Step 13 — Delete a task (ADMIN only)**
```
DELETE /api/organizations/1/projects/1/tasks/1
```
Expected: `204 No Content`.

---

## Interview Q&A

### Q: Why is the task URL nested three levels deep?

Each level is an authorization scope. To access a task, the system checks: (1) is the user a member of this org? (2) does this project belong to this org? (3) does this task belong to this project? Nesting encodes all three scopes in the URL. Without nesting, you'd need separate queries to discover ownership at each level.

### Q: How do optional query parameter filters work?

`@RequestParam(required = false)` injects `null` if the parameter isn't present in the URL. In the service, each filter check starts with a null guard: `status == null || t.getStatus() == status`. A null parameter means "no filter" — every task passes that condition. Multiple filters compose with AND — a task must pass all non-null filters to appear in the results.

### Q: How do you assign a task to a user?

Send `assignedToId` in the request body. The service calls `resolveAssignee()` which first checks that the target user is an org member, then loads the User entity. This prevents assigning tasks to users outside the organization. Setting `assignedToId: null` in an update request unassigns the task.

### Q: What's the difference between `@PathVariable` and `@RequestParam`?

`@PathVariable` extracts values embedded in the URL path: `/tasks/42` → `@PathVariable Long id` gets `42`. `@RequestParam` extracts values from the query string: `/tasks?status=TODO` → `@RequestParam TaskStatus status` gets `TaskStatus.TODO`. Path variables identify the resource. Query params filter or configure the response.

### Q: Why do you use Java Streams for filtering instead of JPQL?

Three reasons: (1) stream filtering is trivially unit testable with plain Java — no database needed; (2) JPQL with nullable enum parameters has type-inference issues in Hibernate 6; (3) the filtering logic stays in the service layer where business rules belong. The trade-off is memory — all tasks load before filtering. For production with large datasets, JPA Specifications push filtering to the database.

### Q: How does `@PrePersist` interact with the service defaults?

`@PrePersist` runs just before Hibernate executes the INSERT. The service sets `priority(request.getPriority())` — if the client sent null, the entity field is null. Then `@PrePersist` fires and sets the default: `if (priority == null) priority = Priority.MEDIUM`. This means defaults are always enforced at the database layer, even if someone bypasses the service.

### Q: How would you scale this to hundreds of thousands of tasks?

Three changes: (1) Move filtering from streams to JPA Specifications so WHERE clauses run in the database. (2) Add pagination — `Pageable` parameter in the repository, `Page<Task>` return type, `page` and `size` query params in the controller. (3) Add database indexes on `status`, `priority`, and `assigned_to` columns — without indexes, filtering on these columns is a full table scan.

### Q: What HTTP status code does DELETE return and why?

`204 No Content`. A `204` means the request succeeded but there's no response body. This is the correct REST status for delete operations — the resource is gone, there's nothing to return. `200 OK` would imply a body. `202 Accepted` would mean the deletion is asynchronous (not the case here).

---

## What's Next

Phase 7 — Comments on tasks.

- Comment entity (task → user → comment text + timestamp)
- CommentRepository
- CommentService (MEMBER/ADMIN create; any member read; creator/ADMIN delete)
- CommentController: `POST/GET /tasks/{id}/comments`, `DELETE /tasks/{id}/comments/{commentId}`
