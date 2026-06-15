# Phase 8 — Global Exception Handling & Validation
## Complete Interview-Ready Documentation

---

## What Was Built / Changed

| File | Change |
|------|--------|
| `exception/ForbiddenException.java` | New — custom 403 exception for RBAC failures |
| `exception/ErrorResponse.java` | New — single unified error shape for all responses |
| `exception/GlobalExceptionHandler.java` | Rewritten — 8 handlers, all returning the same JSON shape |
| `service/OrganizationService.java` | RBAC guards now throw `ForbiddenException` instead of `RuntimeException` |
| `service/ProjectService.java` | Same |
| `service/TaskService.java` | Same |
| `service/CommentService.java` | Same |
| `dto/request/CreateTaskRequest.java` | Added `@Size` on title and description |
| `dto/request/UpdateTaskRequest.java` | Same |
| `dto/request/CreateCommentRequest.java` | Added `@Size(max=5000)` on content |

---

## Part 1 — The Unified Error Shape

Before Phase 8, the API returned two different JSON shapes for errors:

**Old — general error:**
```json
{ "status": 404, "message": "Task not found with id: 5", "timestamp": "2026-06-14T10:30:00" }
```

**Old — validation error:**
```json
{ "status": 400, "errors": { "title": "Title is required" }, "timestamp": "..." }
```

Two different shapes means the frontend needs to write two different parsing functions. That's bad API design.

**New — every error now looks like this:**
```json
{
  "error": "Not Found",
  "message": "Task not found with id: 5",
  "status": 404,
  "timestamp": "2026-06-14T10:30:00"
}
```

**New — validation error has the same base shape + one extra field:**
```json
{
  "error": "Validation Failed",
  "message": "One or more fields are invalid",
  "status": 400,
  "timestamp": "2026-06-14T10:30:00",
  "fieldErrors": {
    "title": "Title must be between 2 and 200 characters",
    "email": "Must be a valid email address"
  }
}
```

`fieldErrors` is only present when it has a value. This is controlled by `@JsonInclude(JsonInclude.Include.NON_NULL)` on `ErrorResponse` — Jackson omits null fields from the JSON output.

**Interview answer:** "Consistent error shapes are a contract with the client. If validation errors return a different structure than 404 errors, every frontend developer needs to handle each case differently. With a unified shape, they write one error handler: read `error` for the category, `message` for the human-readable description, `fieldErrors` for specific fields if present. This is the same philosophy behind RFC 7807 (Problem Details for HTTP APIs)."

---

## Part 2 — ForbiddenException: The Missing 403

Before Phase 8, every service guard method threw `RuntimeException`. The handler caught all `RuntimeException` and returned `400 Bad Request`.

This was wrong for RBAC failures:
- `400 Bad Request` means "you sent bad data"
- `403 Forbidden` means "your request was valid but you don't have permission"

**The fix — a dedicated exception class:**
```java
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
```

**Handler that catches it:**
```java
@ExceptionHandler(ForbiddenException.class)
public ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException ex) {
    return build(HttpStatus.FORBIDDEN, "Forbidden", ex.getMessage());
}
```

**In services, RBAC guards now throw ForbiddenException:**
```java
private OrgMember requireMember(Long orgId, Long userId) {
    return orgMemberRepository.findByUserIdAndOrganizationId(userId, orgId)
        .orElseThrow(() -> new ForbiddenException("You are not a member of this organization"));
}
```

**Node.js analogy:**
```javascript
// Express — same concept
if (!isMember) {
  return res.status(403).json({ error: 'Forbidden', message: 'You are not a member' });
}
```

**Which exceptions stay as RuntimeException (400)?**
Not every error is a permission failure. These stay as 400:
- "User is already a member of this organization" — duplicate data, bad request
- "The organization owner cannot be removed" — business rule violation
- "Assignee is not a member of this organization" — invalid input data

**Interview answer:** "403 and 400 communicate different things to the client. A 400 tells the client to fix their request data. A 403 tells them to get the right permissions — fixing the data won't help. Mixing the two forces clients to parse error messages to know what to do, which is fragile. Using the correct status code makes the API self-documenting."

---

## Part 3 — Handler Priority: How Spring Picks the Right One

`ForbiddenException extends RuntimeException`. Both have handlers. How does Spring know which to call?

```java
@ExceptionHandler(ForbiddenException.class)  // more specific
public ResponseEntity<...> handleForbidden(ForbiddenException ex) { ... }

@ExceptionHandler(RuntimeException.class)    // less specific
public ResponseEntity<...> handleRuntime(RuntimeException ex) { ... }
```

Spring's `@ExceptionHandler` resolution works like method overloading — it matches the **most specific type** in the exception hierarchy. When a `ForbiddenException` is thrown, Spring finds two matching handlers (`ForbiddenException` and `RuntimeException`). It picks `ForbiddenException` because it's further down the inheritance chain (more specific).

**Node.js analogy:** Similar to how Express error middleware works — if you have two `app.use((err, req, res, next) => ...)` handlers, the first match wins. In Spring, the match is by type specificity, not order.

**Interview answer:** "Spring resolves `@ExceptionHandler` methods by exception type specificity. The most specific type in the inheritance chain wins. This allows you to have a generic fallback (`RuntimeException`) that catches everything not otherwise handled, while specific exceptions get targeted handlers. It's the same principle as catching `IOException` before `Exception` in a try-catch block."

---

## Part 4 — The 8 Handlers and What Each Covers

| Handler | Catches | Returns | Scenario |
|---------|---------|---------|----------|
| `ResourceNotFoundException` | Our custom exception | 404 | Task/org/project not found |
| `ForbiddenException` | Our custom exception | 403 | RBAC denial |
| `AccessDeniedException` | Spring Security | 403 | `@PreAuthorize` failure |
| `MethodArgumentNotValidException` | `@Valid` failure | 400 + fieldErrors | Missing required field, bad email |
| `MethodArgumentTypeMismatchException` | Bad query param type | 400 | `?status=INVALID` |
| `HttpMessageNotReadableException` | Bad JSON body | 400 | Malformed JSON, bad enum in body |
| `RuntimeException` | Any other RuntimeException | 400 | Business logic violations |
| `Exception` | Everything else | 500 | True unexpected errors |

### Handler 5: `MethodArgumentTypeMismatchException`

This is triggered by invalid enum values in query parameters. For example:
```
GET /tasks?status=INVALID_VALUE
```

Without this handler, Spring returns a raw 500 with a stack trace. With it:
```json
{
  "error": "Bad Request",
  "message": "Invalid value 'INVALID_VALUE' for parameter 'status'",
  "status": 400,
  "timestamp": "..."
}
```

### Handler 6: `HttpMessageNotReadableException`

Triggered by:
- Sending `{}` where a required field is expected (Jackson can't deserialize)
- Invalid enum in the request body: `"priority": "SUPER_HIGH"` when `SUPER_HIGH` is not a valid `Priority` value

Without this handler, Spring returns a raw 500. With it, you get a clean 400.

### Handler 8: `Exception` (catch-all)

The message says "An unexpected error occurred" — not the actual exception message. This is intentional. The actual message might contain sensitive information (SQL table names, file paths, internal IDs). The 500 handler hides the internals from the client.

---

## Part 5 — @JsonInclude: Hiding Null Fields

```java
@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ErrorResponse {
    private String error;
    private String message;
    private int status;
    private LocalDateTime timestamp;
    private Map<String, String> fieldErrors;  // null for non-validation errors
}
```

`@JsonInclude(Include.NON_NULL)` tells Jackson: "when serializing this object to JSON, skip any field whose value is null."

Without it, non-validation errors would look like:
```json
{ "error": "Not Found", "message": "...", "status": 404, "timestamp": "...", "fieldErrors": null }
```

With it:
```json
{ "error": "Not Found", "message": "...", "status": 404, "timestamp": "..." }
```

`fieldErrors` simply doesn't appear when it's null. The client checks `if (response.fieldErrors)` — if absent, there are no field-level errors.

---

## Part 6 — Validation Annotations Added

### Task DTOs

```java
@NotBlank(message = "Title is required")
@Size(min = 2, max = 200, message = "Title must be between 2 and 200 characters")
private String title;

@Size(max = 2000, message = "Description cannot exceed 2000 characters")
private String description;
```

`@NotBlank` alone prevents empty/null strings but allows any length. `@Size` adds bounds. Without bounds, a user could submit a 10MB title — valid to `@NotBlank`, stored in the database, but a potential DoS vector.

`description` is optional (no `@NotBlank`) but bounded — you can omit it, but if present it can't be a novel.

### Comment DTO

```java
@NotBlank(message = "Comment content cannot be empty")
@Size(max = 5000, message = "Comment cannot exceed 5000 characters")
private String content;
```

5000 characters is generous (about 3-4 paragraphs of text) but prevents abuse.

### Complete validation coverage across all DTOs

| DTO | Validated fields |
|-----|-----------------|
| `RegisterRequest` | name (NotBlank), email (NotBlank + Email), password (NotBlank + Size min 6) |
| `LoginRequest` | email (NotBlank + Email), password (NotBlank) |
| `CreateOrgRequest` | name (NotBlank + Size 2-100) |
| `InviteMemberRequest` | email (NotBlank + Email), role (NotNull) |
| `CreateProjectRequest` | name (NotBlank + Size 2-100) |
| `UpdateProjectRequest` | name (NotBlank + Size 2-100) |
| `CreateTaskRequest` | title (NotBlank + Size 2-200), description (Size max 2000) |
| `UpdateTaskRequest` | title (NotBlank + Size 2-200), description (Size max 2000) |
| `CreateCommentRequest` | content (NotBlank + Size max 5000) |

**Interview answer:** "We validate at the API boundary — the DTO layer. Validation here means invalid data never reaches the service or database. `@NotBlank` prevents empty strings (unlike `@NotNull` which only prevents null — an empty string `""` passes `@NotNull`). `@Size` prevents buffer attacks and ensures database column limits aren't exceeded at runtime."

---

## curl Testing Commands

**Restart the app first** — then test all the error paths.

**Test 1 — 404 Not Found**
```bash
curl -s http://localhost:8080/api/organizations/999/projects/1/tasks \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool
```
Expected:
```json
{ "error": "Not Found", "message": "Project not found with id: 1", "status": 404, ... }
```

**Test 2 — 403 Forbidden (not a member)**

Register a second user then try to access org 1 with their token:
```bash
curl -s -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"name":"Bob","email":"bob@test.com","password":"bob123"}' | python3 -m json.tool

BOB_TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"bob@test.com","password":"bob123"}' | python3 -c "import sys,json; print(json.load(sys.stdin)['token'])")

curl -s http://localhost:8080/api/organizations/1/projects \
  -H "Authorization: Bearer $BOB_TOKEN" | python3 -m json.tool
```
Expected:
```json
{ "error": "Forbidden", "message": "You are not a member of this organization", "status": 403, ... }
```

**Test 3 — 400 Validation (missing title)**
```bash
curl -s -X POST http://localhost:8080/api/organizations/1/projects/1/tasks \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"priority":"HIGH"}' | python3 -m json.tool
```
Expected:
```json
{
  "error": "Validation Failed",
  "message": "One or more fields are invalid",
  "status": 400,
  "fieldErrors": { "title": "Title is required" }
}
```

**Test 4 — 400 Invalid enum in query param**
```bash
curl -s "http://localhost:8080/api/organizations/1/projects/1/tasks?status=INVALID" \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool
```
Expected:
```json
{ "error": "Bad Request", "message": "Invalid value 'INVALID' for parameter 'status'", "status": 400, ... }
```

**Test 5 — 400 Malformed JSON**
```bash
curl -s -X POST http://localhost:8080/api/organizations/1/projects/1/tasks \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d 'this is not json' | python3 -m json.tool
```
Expected:
```json
{ "error": "Bad Request", "message": "Malformed JSON or invalid field value in request body", "status": 400, ... }
```

**Test 6 — 400 Invalid enum in body**
```bash
curl -s -X POST http://localhost:8080/api/organizations/1/projects/1/tasks \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"title":"Test task","priority":"SUPER_HIGH"}' | python3 -m json.tool
```
Expected:
```json
{ "error": "Bad Request", "message": "Malformed JSON or invalid field value in request body", "status": 400, ... }
```

---

## Interview Q&A

### Q: What is `@RestControllerAdvice` and how is it different from `@ControllerAdvice`?

`@ControllerAdvice` is a global component that intercepts exceptions from all controllers. `@RestControllerAdvice` is `@ControllerAdvice` + `@ResponseBody` — it automatically serializes the return value to JSON. Without `@ResponseBody`, the return value would be treated as a view name (like in server-side rendering). For a REST API, you always use `@RestControllerAdvice`.

### Q: Why is `Exception.class` the last handler and not the first?

Spring matches exception handlers from most specific to least specific. If `Exception.class` were first, every exception would match it — the other handlers would never run. By putting it last (as the catch-all), specific exceptions like `ResourceNotFoundException` get their targeted handlers. The `Exception` handler only fires when no other handler matches.

### Q: What is the difference between `@NotNull` and `@NotBlank`?

`@NotNull` only rejects `null`. `@NotBlank` rejects `null`, empty string `""`, and whitespace-only `"   "`. For string fields, `@NotBlank` is almost always what you want. `@NotNull` is appropriate for non-string types like `Role role` where you want to prevent null but there's no concept of "blank."

### Q: How does `@Size` work on optional fields?

`@Size` on an optional field (no `@NotBlank`) only runs when the field has a value. If the description is null (client didn't send it), `@Size` is not triggered. If it's present, `@Size(max=2000)` ensures it doesn't exceed 2000 characters. The combination of no `@NotBlank` + `@Size` = "optional but bounded if provided."

### Q: What is `@JsonInclude(Include.NON_NULL)` doing?

It's a Jackson annotation that tells the JSON serializer to skip null fields. Without it, every `ErrorResponse` would contain `"fieldErrors": null` even for non-validation errors. With it, `fieldErrors` simply doesn't appear in the JSON output when it's null. This keeps non-validation error responses clean and keeps the validation error response additive (same base shape + an extra field).

### Q: How do you prevent stack traces from leaking in production?

The `Exception.class` catch-all handler returns a generic message: "An unexpected error occurred." It deliberately does not return `ex.getMessage()`. A real exception message might contain SQL queries, table names, file paths, or internal identifiers — all useful to an attacker. In production, you'd also configure `server.error.include-stacktrace=never` in `application.properties` to ensure Spring's default error page never includes stack traces either.

---

## What's Next

Phase 9 — Swagger / OpenAPI documentation annotations.

- `@Tag`, `@Operation`, `@ApiResponse` on all controllers
- `@Schema` on all DTOs
- `@Parameter` on path/query params
- Result: fully documented API explorer at `/swagger-ui.html`
