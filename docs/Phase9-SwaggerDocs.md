# Phase 9 — API Documentation (Swagger / OpenAPI)
## Complete Interview-Ready Documentation

---

## What Was Built / Changed

| File | Change |
|------|--------|
| `config/SwaggerConfig.java` | Enhanced — added description, contact, tag ordering |
| `controller/AuthController.java` | Added `@Tag`, `@Operation`, `@ApiResponse`, `@SecurityRequirements` on public endpoints |
| `controller/OrganizationController.java` | Added `@Tag`, `@Operation`, `@ApiResponse`, `@Parameter` |
| `controller/ProjectController.java` | Same |
| `controller/TaskController.java` | Same + multi-line `@Operation` description for query params |
| `controller/CommentController.java` | Same |

---

## Live URL

Start the app, then open:

```
http://localhost:8080/swagger-ui.html
```

### How to use the live docs in 3 steps

**Step 1 — Register or login**
- Expand `Authentication` → `POST /api/auth/register` → click "Try it out" → fill form → Execute
- Or use `POST /api/auth/login` if already registered
- Copy the `token` value from the response

**Step 2 — Authorize**
- Click the **Authorize** button (🔒) in the top right
- Paste just the token (no "Bearer " prefix — Swagger adds it automatically)
- Click Authorize → Close

**Step 3 — Test any endpoint**
- Every endpoint now sends `Authorization: Bearer <token>` automatically
- Endpoints show their required role, possible status codes, and parameter descriptions

---

## Part 1 — Annotation Hierarchy: From Project to Endpoint

OpenAPI documentation in Spring is built layer by layer:

```
SwaggerConfig.java             ← API-level: title, description, auth scheme, tag order
  @Tag on controller class     ← group level: groups endpoints under a named section
    @Operation on method       ← endpoint level: summary (one line) + description (detail)
      @ApiResponse entries     ← response level: each possible HTTP status code
        @Parameter on args     ← parameter level: path vars and query params
```

Each layer appears in the Swagger UI in exactly this hierarchy. A recruiter or developer looking at the UI sees: section name → endpoint summary → click to expand → description → parameters → responses.

**Node.js analogy:** This is JSDoc but for HTTP endpoints. In Node.js/Express with OpenAPI you'd use `swagger-jsdoc` and write YAML comments above each route. Spring reads Java annotations instead of comments, which means the docs are type-checked and can't go out of sync with the code the way YAML comments can.

---

## Part 2 — @Tag: Grouping Endpoints

```java
@Tag(name = "Tasks", description = "Full task lifecycle — create, assign, filter, update, delete.")
public class TaskController { ... }
```

`@Tag` on the controller class groups all its endpoints under the same named section in the Swagger UI. SwaggerConfig also declares the tags in order:

```java
.tags(List.of(
    new Tag().name("Authentication").description("..."),
    new Tag().name("Organizations").description("..."),
    new Tag().name("Projects").description("..."),
    new Tag().name("Tasks").description("..."),
    new Tag().name("Comments").description("...")
))
```

**Why declare tags in SwaggerConfig AND on controllers?**

The `@Tag` on the controller associates endpoints to a group. The `.tags(List.of(...))` in SwaggerConfig controls the **display order** of those groups. Without the explicit list, groups appear in alphabetical order. With it, they appear in the logical flow order: Auth → Orgs → Projects → Tasks → Comments.

**Interview answer:** "Tags in OpenAPI serve as logical groupings — like chapters in the API documentation. The tag name in `@Tag` must exactly match the tag name in `SwaggerConfig.tags()` for the ordering to apply. This is a two-step pattern: annotate to associate, declare in config to order."

---

## Part 3 — @Operation: Summary vs Description

```java
@Operation(
    summary = "List tasks with optional filters",
    description = """
            Returns all tasks in the project. All filters are optional and combinable:
            - `?status=TODO` — filter by status (TODO, IN_PROGRESS, DONE, CANCELLED)
            - `?priority=HIGH` — filter by priority (LOW, MEDIUM, HIGH, CRITICAL)
            - `?assignedTo=1` — filter by assignee user ID

            Results are sorted newest-first.
            """
)
```

- `summary` — one line. Appears in the collapsed endpoint row. Should be scannable.
- `description` — multi-line markdown. Appears when you expand the endpoint. Explains nuance, defaults, business rules.

Java 15+ text blocks (`"""..."""`) make multi-line descriptions readable in code — no string concatenation needed.

**What goes in description vs summary?**
- Summary: the verb + noun. "Create a task", "List tasks with optional filters"
- Description: defaults, constraints, role requirements, what happens on edge cases

**Interview answer:** "Summary should answer 'what does this do?' in under 10 words. Description answers 'what do I need to know to use this?' — defaults, valid values, RBAC requirements, edge cases. The separation keeps the summary clean for scanning while preserving all the detail developers actually need."

---

## Part 4 — @ApiResponse: Documenting Every Status Code

```java
@ApiResponses({
    @ApiResponse(responseCode = "201", description = "Task created"),
    @ApiResponse(responseCode = "400", description = "Validation error or assignee not in org"),
    @ApiResponse(responseCode = "401", description = "Not authenticated"),
    @ApiResponse(responseCode = "403", description = "Caller is VIEWER"),
    @ApiResponse(responseCode = "404", description = "Task not found")
})
```

Every status code that can be returned is documented. This creates the "Responses" table in the Swagger UI.

**Why document 400 AND 403 separately?**

They mean different things and the client needs to handle them differently:
- `400` → fix your data (blank title, invalid priority value, assignee not in org)
- `403` → get permission (your role doesn't allow this, you're not a member)

A frontend developer reading these knows exactly what to show the user in each case: "Check your input" vs "Contact an admin."

**Pattern for which status codes to document:**

| Endpoint type | Always document |
|--------------|-----------------|
| POST (create) | 201, 400, 401, 403 |
| GET (read) | 200, 401, 403, 404 |
| PUT (update) | 200, 400, 401, 403, 404 |
| DELETE | 204, 401, 403, 404 |

---

## Part 5 — @SecurityRequirements: Marking Public Endpoints

By default, every endpoint inherits the global JWT security requirement set in `SwaggerConfig`:

```java
.addSecurityItem(new SecurityRequirement().addList("Bearer Authentication"))
```

This means every endpoint shows a lock icon (🔒) in the Swagger UI and requires a token to test. But `/api/auth/register` and `/api/auth/login` are public — they're how you get the token in the first place.

**Fix: `@SecurityRequirements` with no arguments overrides the global requirement for that endpoint:**

```java
@PostMapping("/login")
@SecurityRequirements   // empty = no security requirement = public
@Operation(summary = "Log in and receive JWT token", ...)
public ResponseEntity<AuthResponse> login(...) { ... }
```

Without this, the Swagger UI would show a lock on the login endpoint, which confuses new users — they'd try to authorize before they have a token.

**Interview answer:** "`@SecurityRequirements` (plural, empty) at the method level overrides the global security requirement. The global setting is an `addSecurityItem` in the OpenAPI bean, which applies to all endpoints. Empty `@SecurityRequirements` removes that override for specific operations. This is the correct way to mark public endpoints when global auth is configured."

---

## Part 6 — @Parameter: Documenting Path and Query Params

```java
@Parameter(description = "Filter by status", example = "TODO")
@RequestParam(required = false) TaskStatus status
```

`@Parameter` adds:
- `description` — shown next to the input box in Swagger UI
- `example` — pre-filled value, so testers don't need to guess valid values

For path variables:
```java
@Parameter(description = "Organization ID", example = "1")
@PathVariable Long orgId
```

The `example = "1"` pre-fills the input field with `1` — useful for demonstrating the API without making testers type IDs.

**What NOT to document with @Parameter:**

Don't add `@Parameter` to `Authentication authentication` — Swagger ignores Spring Security parameters automatically. Adding `@Parameter` to it would create a spurious "authentication" input box in the UI.

---

## Part 7 — What the Swagger UI Now Shows

### Authentication section
- `POST /register` — no lock, no token needed, "Try it out" works immediately
- `POST /login` — no lock, copy the token from the response
- `GET /me` — lock icon, requires token

### Tasks section (most detailed)
The GET list endpoint shows three optional query param boxes pre-filled with examples:
- `status`: dropdown or text field, example `TODO`
- `priority`: dropdown or text field, example `HIGH`
- `assignedTo`: number field, example `1`

The description shows all valid enum values for status and priority.

### All sections
Every endpoint shows:
- A colored method badge (blue GET, green POST, orange PUT, red DELETE)
- The URL with path variable placeholders
- The one-line summary
- Click to expand: full description + parameters + request body schema + response codes

---

## Interview Q&A

### Q: What is OpenAPI / Swagger and why is it valuable?

OpenAPI is a standard specification for describing REST APIs. Swagger UI is a tool that reads an OpenAPI spec and generates an interactive HTML page. The value is twofold: (1) documentation stays in sync with code automatically — annotation changes update the spec; (2) the UI is a test client, so developers and QA can test the API without Postman or curl. For a recruiter, the Swagger URL is a live demo of the entire system.

### Q: What is `springdoc-openapi` and how does it work?

`springdoc-openapi` scans your Spring Boot application at startup, reads all `@RestController` classes, their `@RequestMapping` methods, `@RequestBody` parameters, and Swagger annotations (`@Operation`, `@ApiResponse`, `@Tag`). It generates an OpenAPI 3.0 JSON spec at `/api-docs`. The Swagger UI is a React app that reads this JSON and renders the interactive page. No separate spec file to maintain.

### Q: Why use `@ApiResponses` and not just `@Operation`?

`@Operation` holds the endpoint-level metadata (summary, description). Response codes are a separate concern — they have their own annotation `@ApiResponse` because there can be many. `@ApiResponses` is just a container for multiple `@ApiResponse` entries. Java doesn't allow duplicate annotations on the same element without a container, so `@ApiResponses({ @ApiResponse(...), @ApiResponse(...) })` is the pattern.

### Q: How do you make Swagger work with JWT in Spring Security?

Three parts: (1) In `SwaggerConfig`, add a `SecurityScheme` of type `HTTP`, scheme `bearer`, format `JWT`. (2) Add a global `SecurityRequirement` that references this scheme — this tells Swagger that all endpoints require this scheme by default. (3) Use `@SecurityRequirements` (empty) on public endpoints to opt out of the global requirement. When a user clicks Authorize and pastes a token, Swagger UI adds `Authorization: Bearer <token>` to every subsequent request automatically.

### Q: What is the `@Tag` ordering mechanism?

If you only use `@Tag` on controller classes, Swagger displays tag groups alphabetically. To control the order, declare the tags explicitly in the `OpenAPI` bean using `.tags(List.of(...))` in the same order you want them displayed. The tag names must exactly match — it's a string comparison. This gives you control over the reading flow: Auth first, then Orgs, then Projects, etc.

---

## Shareable URL (when app is running locally)

```
http://localhost:8080/swagger-ui.html
```

For a recruiter demo:
- Run the app: `mvn spring-boot:run` or run `TaskflowApiApplication` from IntelliJ
- Open the URL in any browser
- The full API is explorable without any additional tools

For sharing the raw OpenAPI spec (for importing into Postman, Insomnia, or other tools):
```
http://localhost:8080/api-docs
```

This JSON can be imported into Postman: File → Import → Link → paste the URL.

---

## What's Next

Phase 10 — Unit Tests (JUnit 5 + Mockito).

- Test `AuthService`: register, login, duplicate email
- Test `TaskService`: create, getAll with filters, RBAC enforcement
- Test `GlobalExceptionHandler`: each error type returns correct status + JSON shape
- Deliverable: Test suite that proves business rules are correct independently of the running server
