# Phase 7 — Comments
## Complete Interview-Ready Documentation

---

## What Was Built

| File | Layer | Purpose |
|------|-------|---------|
| `repository/CommentRepository.java` | Repository | DB queries for comments |
| `dto/request/CreateCommentRequest.java` | DTO | Request body to post a comment |
| `dto/response/CommentResponse.java` | DTO | Comment data returned to client |
| `service/CommentService.java` | Service | Create, list, delete + RBAC logic |
| `controller/CommentController.java` | Controller | 3 HTTP endpoints |

`entity/Comment.java` was already scaffolded in Phase 2 — Phase 7 completes the feature layer around it.

---

## The 3 API Endpoints

| Method | URL | Who can call | What it does |
|--------|-----|-------------|--------------|
| POST | `/api/organizations/{orgId}/projects/{projectId}/tasks/{taskId}/comments` | MEMBER, ADMIN | Post a comment on a task |
| GET | `/api/organizations/{orgId}/projects/{projectId}/tasks/{taskId}/comments` | Any member | List all comments on a task (oldest first) |
| DELETE | `/api/organizations/{orgId}/projects/{projectId}/tasks/{taskId}/comments/{commentId}` | Comment owner OR ADMIN | Delete a comment |

---

## Part 1 — 4-Level URL Nesting

```
/api/organizations/{orgId}/projects/{projectId}/tasks/{taskId}/comments
```

Comments are nested four levels deep. Each level is a scope check:

| Level | Check |
|-------|-------|
| `{orgId}` | User must be a member of this org |
| `{projectId}` | Project must belong to this org |
| `{taskId}` | Task must belong to this project |
| `{commentId}` | Comment must belong to this task |

Every scope check is a `findBy{Field}And{ParentField}` query. A user who guesses a comment ID from a different task gets a 404 — the comment is invisible unless all parent IDs match.

**Node.js analogy:**
```javascript
// Express — same pattern
router.delete('/orgs/:orgId/projects/:projectId/tasks/:taskId/comments/:commentId',
  auth, async (req, res) => {
    const { orgId, projectId, taskId, commentId } = req.params;
  });
```
Spring's `@RequestMapping` + `@DeleteMapping("/{commentId}")` compose the same 4-level path. The controller class holds the first 3 segments; the method adds the 4th.

**Why no update endpoint?**

A deliberate product decision. Most comment systems (GitHub Issues, Jira, Slack) allow delete but not edit — edited comments create confusion about what was originally said. If you need edit, you'd add `PATCH /{commentId}` with the same owner-or-admin RBAC pattern. Keeping it out keeps the API surface minimal.

**Interview answer:** "We don't expose a PATCH for comments by design. Edit history creates complexity — you'd need to store previous versions or at least flag that the comment was edited. Delete is sufficient for moderation. If the product requires editing, the PATCH endpoint adds less than 20 lines of code — it's not a missing feature, it's a deferred one."

---

## Part 2 — CommentRepository

```java
List<Comment> findByTaskIdOrderByCreatedAtAsc(Long taskId);
Optional<Comment> findByIdAndTaskId(Long id, Long taskId);
```

### `findByTaskIdOrderByCreatedAtAsc`

Generated SQL:
```sql
SELECT * FROM comments WHERE task_id = ? ORDER BY created_at ASC
```

`ASC` (ascending) — oldest comment first. This is the natural thread order: you read a conversation top-to-bottom in the order it happened. Compare this to task lists, which used `DESC` (newest task first, like an inbox). The sort order reflects how humans read each resource type.

### `findByIdAndTaskId`

Generated SQL:
```sql
SELECT * FROM comments WHERE id = ? AND task_id = ?
```

Security scope: a comment can only be found if it belongs to the specified task. Prevents accessing a comment ID from a different task thread.

---

## Part 3 — The New Permission Pattern: Owner OR Admin

All previous phases used one of three guards: `requireMember`, `requireWriteAccess`, `requireAdmin`. Phase 7 introduces a fourth pattern — **owner or admin**:

```java
private void requireDeleteAccess(Long orgId, Long userId, Comment comment) {
    OrgMember member = requireMember(orgId, userId);
    boolean isOwner = comment.getCreatedBy().getId().equals(userId);
    boolean isAdmin = member.getRole() == Role.ADMIN;
    if (!isOwner && !isAdmin) {
        throw new RuntimeException("You can only delete your own comments");
    }
}
```

**Why not just check isOwner?**

An admin needs to moderate the community — they must be able to remove comments that violate guidelines even if they didn't write them. A MEMBER who wrote a comment can retract it. A VIEWER cannot delete anyone's comment (they can't even post, so they'd never have one to delete — but the guard catches it anyway because `requireMember` fires first and VIEWERs do pass that check, so we need the explicit role logic here).

**RBAC matrix for comments:**

| Role | POST comment | GET comments | DELETE own | DELETE others |
|------|-------------|-------------|-----------|--------------|
| VIEWER | ❌ | ✅ | N/A | ❌ |
| MEMBER | ✅ | ✅ | ✅ | ❌ |
| ADMIN | ✅ | ✅ | ✅ | ✅ |

**Interview answer:** "We compose two checks: is the user the comment author, or are they an admin? Either condition allows deletion. This is the principle of least privilege extended — you get the minimum access you need for your role (author deletes their own, admin deletes anything for moderation). It's more nuanced than a simple RBAC tier, but it maps directly to the real-world business rule."

---

## Part 4 — Scope Validation Chain in Service Methods

Notice that every service method validates the full parent chain before touching comments:

```java
public CommentResponse createComment(Long orgId, Long projectId, Long taskId, ...) {
    User currentUser = getUser(email);
    requireWriteAccess(orgId, currentUser.getId());   // ← org membership + role
    getProjectInOrg(projectId, orgId);                // ← project belongs to org
    Task task = getTaskInProject(taskId, projectId);  // ← task belongs to project
    // now safe to work with the comment
}
```

**Why validate all 3 parent levels even for a create?**

You could skip to just verifying org membership, but then a malicious user could post a comment on a task in a project they don't control by guessing IDs. The chain ensures:
- The org exists and the user is a member
- The project belongs to that org (not some other org)
- The task belongs to that project (not some other project)

Each check narrows the scope. Without the chain, any valid org member could comment on any task in the system by guessing valid IDs.

---

## Part 5 — No Update = Simpler Design

CommentService has only 3 methods (create, getAll, delete) compared to TaskService's 5 (create, getAll, getOne, update, delete).

Comments have no `getById` endpoint either. You always fetch the full thread (`GET /comments`) and get all of them. There's no business reason to fetch a single comment in isolation — you'd never link to one individual comment the way you'd link to a specific task.

This is intentional minimalism: only expose what the product actually needs. Adding endpoints is easy; removing them (because clients depend on them) is hard.

---

## curl Testing Commands

**Prerequisite:** App running, token set from Phase 6 tests. Re-use `TOKEN` from before, or re-login:

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@test.com","password":"alice123"}' | python3 -c "import sys,json; print(json.load(sys.stdin)['token'])")
```

**Post a comment on task 1**
```bash
curl -s -X POST http://localhost:8080/api/organizations/1/projects/1/tasks/1/comments \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"content":"This is a blocker — needs urgent fix."}' | python3 -m json.tool
```

**Post a second comment**
```bash
curl -s -X POST http://localhost:8080/api/organizations/1/projects/1/tasks/1/comments \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"content":"I can take this. Will have a fix by tomorrow."}' | python3 -m json.tool
```

**List all comments (oldest first)**
```bash
curl -s http://localhost:8080/api/organizations/1/projects/1/tasks/1/comments \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool
```
Expected: array of 2 comments in posted order.

**Delete comment 1 (as owner)**
```bash
curl -s -X DELETE http://localhost:8080/api/organizations/1/projects/1/tasks/1/comments/1 \
  -H "Authorization: Bearer $TOKEN" -w "\nHTTP Status: %{http_code}\n"
```
Expected: `HTTP Status: 204`

**Verify it's gone**
```bash
curl -s http://localhost:8080/api/organizations/1/projects/1/tasks/1/comments \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool
```
Expected: only comment 2 remains.

**Try empty comment (validation)**
```bash
curl -s -X POST http://localhost:8080/api/organizations/1/projects/1/tasks/1/comments \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"content":""}' | python3 -m json.tool
```
Expected: `400 Bad Request` — "Comment content cannot be empty"

---

## Interview Q&A

### Q: Why are comments ordered oldest-first (ASC) but tasks are ordered newest-first (DESC)?

Sort order reflects user intent. A task list is like an inbox — you want to see the most recent work first. A comment thread is a conversation — you read it chronologically, top-to-bottom, the way it happened. The `OrderByCreatedAtAsc` vs `OrderByCreatedAtDesc` difference in the repository method name is a product decision, not a technical one.

### Q: How does the "owner OR admin can delete" check work?

After verifying the user is a member, we check two booleans: `isOwner` (comment's `createdBy.id` equals current user's id) and `isAdmin` (member's role is ADMIN). If neither is true, we throw. The OR means either condition is sufficient. This can't be expressed as a simple tier check like the earlier phases — it requires reading the comment's author before making the decision.

### Q: Why do you validate org → project → task before operating on a comment?

Without the full chain, an org member could interact with comments on tasks from a completely different project or org by guessing IDs. Each `findBy{X}And{Parent}` query enforces containment: the resource must exist within the parent specified in the URL. This is called "authorization by containment" — the URL itself is part of the access control.

### Q: Why is there no GET single comment endpoint?

Comments are only meaningful as a thread — no one navigates to a single comment in isolation. Exposing `GET /comments/{id}` would add surface area with no product use case. REST doesn't require you to expose every CRUD operation; expose only what the client actually needs.

### Q: What prevents a VIEWER from deleting comments?

The chain: `requireMember()` passes for VIEWERs (they are members). Then `requireDeleteAccess()` checks `isOwner` and `isAdmin`. A VIEWER has never posted a comment (blocked at `requireWriteAccess` in create), so `isOwner` is always false for them. `isAdmin` is also false. Both are false → exception. The VIEWER path is blocked, but through the ownership check rather than the role check.

### Q: How would you add "edited" flag to comments?

Two changes: (1) Add `updatedAt` column and `isEdited` boolean to the `Comment` entity, set in `@PreUpdate`. (2) Add a `PATCH /{commentId}` endpoint in the controller and `updateComment()` in the service with the same owner-or-admin RBAC. The response would include `"isEdited": true` when the comment has been modified after creation.

---

## What's Next

Phase 8 — Global Exception Handling & Validation polish.

- Tighten `GlobalExceptionHandler` to return consistent JSON for every error type
- Map all RuntimeExceptions to proper HTTP status codes (400, 403, 404)
- Add `@Valid` coverage audit across all controllers
- Unified error response shape: `{ "error": "...", "status": 400, "timestamp": "..." }`
