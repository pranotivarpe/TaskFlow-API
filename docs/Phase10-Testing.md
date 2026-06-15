# Phase 10 — Unit Testing (JUnit 5 + Mockito)
## Complete Interview-Ready Documentation

---

## What Was Built

| File | Tests | What it covers |
|------|-------|----------------|
| `test/service/AuthServiceTest.java` | 8 tests | register, login, getProfile — happy paths + all error cases |
| `test/service/TaskServiceTest.java` | 12 tests | createTask, getTasks (filters), deleteTask — RBAC + filter logic |

**Total: 21 tests — 21 passed, 0 failed**

---

## Test Results

```
Tests run: 21, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

Run yourself:
```bash
mvn test
```

Or run a single test class in IntelliJ: right-click `AuthServiceTest.java` → Run

---

## Part 1 — What Kind of Tests These Are

These are **unit tests** — they test a single class in isolation. No database, no HTTP, no Spring context. The test runs entirely in memory.

| Test type | What it starts | How fast |
|-----------|---------------|----------|
| Unit test (`@ExtendWith(MockitoExtension.class)`) | Nothing — just Java | ~100ms |
| Integration test (`@SpringBootTest`) | Full Spring context + real DB | 3–5 seconds |

`TaskflowApiApplicationTests` (the existing context load test) is the only integration test — it starts the entire application. All 20 new tests are pure unit tests.

**Node.js analogy:**
- Unit test = Jest with `jest.mock('./repository')` — the real repository never runs
- Integration test = supertest hitting a real Express server with a test database

**Interview answer:** "Unit tests verify business logic in isolation. Mockito replaces all dependencies with controlled fakes, so the test only exercises the class under test. A failing unit test tells you exactly which method broke. Integration tests verify the full stack but are 50× slower and require infrastructure — we use them for smoke testing, not for business logic coverage."

---

## Part 2 — Anatomy of a Test Class

```java
@ExtendWith(MockitoExtension.class)   // ← activates Mockito for this class
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;  // ← fake — no real database calls

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;        // ← real class — the one being tested

    @BeforeEach
    void setUp() {
        // build reusable test objects before each test
    }
}
```

### `@ExtendWith(MockitoExtension.class)`
Activates JUnit 5 + Mockito integration. Without this, `@Mock` and `@InjectMocks` do nothing.

**Node.js analogy:** Like `beforeEach(() => { jest.clearAllMocks() })` — it resets mock state between each test.

### `@Mock`
Creates a fake (mock) implementation of the interface. When you call `userRepository.findByEmail("alice@test.com")`, the mock does nothing by default — you control what it returns using `when(...)`.

### `@InjectMocks`
Creates a real instance of `AuthService` and injects the mocks into its constructor fields. This mimics what Spring's dependency injection does at runtime, but without starting Spring.

### `@BeforeEach`
Runs before every single `@Test` method. Used to build the test data objects (`alice`, `registerRequest`, etc.) so each test starts with a clean state.

**Why not `@BeforeAll`?**
`@BeforeAll` runs once for the entire class — shared mutable state between tests. If one test modifies `alice.setName("changed")`, the next test sees the changed name. `@BeforeEach` gives each test a fresh copy.

---

## Part 3 — The Given / When / Then Pattern

Every test follows one pattern: **given** (set up conditions) → **when** (call the method) → **then** (verify the outcome).

```java
@Test
void login_correctCredentials_returnsToken() {
    // GIVEN: alice exists and password matches
    when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
    when(passwordEncoder.matches("alice123", "hashed_alice123")).thenReturn(true);
    when(jwtService.generateToken(alice)).thenReturn("jwt.token.value");

    // WHEN: login is called
    AuthResponse response = authService.login(loginRequest);

    // THEN: token is returned with correct data
    assertThat(response.getToken()).isEqualTo("jwt.token.value");
    assertThat(response.getEmail()).isEqualTo("alice@test.com");
}
```

This structure makes tests read like a specification: "Given a user with valid credentials, when login is called, the token is returned."

---

## Part 4 — `when(...).thenReturn(...)`: Stubbing

```java
when(userRepository.existsByEmail("alice@test.com")).thenReturn(true);
```

**What this does:**
- "When the mock `userRepository` is called with `existsByEmail("alice@test.com")`, return `true`"
- The real database is never touched
- You completely control what the dependency returns

**Different return scenarios:**
```java
// Return a value
when(repo.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));

// Return empty (simulate "not found")
when(repo.findByEmail("ghost@test.com")).thenReturn(Optional.empty());

// Return true/false for boolean methods
when(repo.existsByEmail("alice@test.com")).thenReturn(false);
```

**Node.js analogy:**
```javascript
// Jest equivalent
jest.spyOn(userRepository, 'findByEmail').mockResolvedValue(alice);
```

`when(...).thenReturn(...)` is synchronous. For async (reactive) code you'd use `thenAnswer(...)` or different Mockito extensions.

---

## Part 5 — `assertThat`: AssertJ Fluent Assertions

AssertJ is the assertion library included with Spring Boot Test. It replaces JUnit's `assertEquals`:

```java
// Old JUnit way — cryptic when it fails
assertEquals("jwt.token.value", response.getToken());
// Error: expected: <jwt.token.value> but was: <null>

// AssertJ way — readable failure message
assertThat(response.getToken()).isEqualTo("jwt.token.value");
// Error: expected "jwt.token.value" but was null

// Multiple assertions, chainable
assertThat(response)
    .extracting("token", "email", "name")
    .containsExactly("jwt.token.value", "alice@test.com", "Alice");
```

**For exception testing:**
```java
assertThatThrownBy(() -> authService.register(registerRequest))
    .isInstanceOf(RuntimeException.class)
    .hasMessage("Email is already registered");
```

`assertThatThrownBy` takes a lambda (the code that should throw), then chains assertions on the caught exception. This replaces the old `@Test(expected = RuntimeException.class)` which couldn't check the message.

---

## Part 6 — Testing Exception Cases

Every service method has two possible outcomes: success or exception. Testing exception cases is as important as testing happy paths.

### Pattern: verify exception type AND message

```java
@Test
void register_duplicateEmail_throwsRuntimeExceptionAndNeverSaves() {
    when(userRepository.existsByEmail("alice@test.com")).thenReturn(true);

    assertThatThrownBy(() -> authService.register(registerRequest))
            .isInstanceOf(RuntimeException.class)
            .hasMessage("Email is already registered");

    // save must never be called when email already exists
    verify(userRepository, never()).save(any());
}
```

Three assertions:
1. **Type** — it's a `RuntimeException` (not some other kind)
2. **Message** — the exact message expected
3. **Side effect** — `save()` was never called (the early return worked)

The third assertion is critical. A bug that throws the right exception but still calls `save()` after would not be caught by just checking the exception type.

### RBAC exception tests

```java
@Test
void createTask_viewerRole_throwsForbiddenException() {
    when(orgMemberRepository.findByUserIdAndOrganizationId(2L, 1L))
        .thenReturn(Optional.of(bobViewer));  // VIEWER role

    assertThatThrownBy(() -> taskService.createTask(1L, 1L, request, "bob@test.com"))
            .isInstanceOf(ForbiddenException.class)
            .hasMessageContaining("VIEWERs cannot");

    verify(taskRepository, never()).save(any());
}
```

`hasMessageContaining(...)` instead of `hasMessage(...)` — partial match. Useful when the message includes a dynamic value you don't want to hardcode exactly.

---

## Part 7 — Testing Filter Logic

The filter tests directly verify the stream-based filtering introduced in Phase 6:

```java
@Test
void getTasks_filterByStatusAndPriority_combinesFilters() {
    when(taskRepository.findByProjectIdOrderByCreatedAtDesc(1L))
            .thenReturn(List.of(todoHighTask, inProgressMediumTask));

    // status=IN_PROGRESS AND priority=HIGH — no task matches both
    List<TaskResponse> results = taskService.getTasks(
            1L, 1L, TaskStatus.IN_PROGRESS, Priority.HIGH, null, "alice@test.com");

    assertThat(results).isEmpty();
}
```

The mock returns a fixed list of 2 tasks. The service applies filters in memory. The test verifies that AND logic works — both conditions must be satisfied.

**Why this test is valuable:**
Without it, a bug like `filter(t -> status == null || t.getStatus() == status)` being written as `filter(t -> status == null && t.getStatus() == status)` (OR swapped to AND) would pass the individual filter tests but fail the combined test — because `null AND ...` is always false.

---

## Part 8 — `verify()`: Confirming Calls Were Made (Or Not Made)

```java
// Assert that save was called exactly once
verify(taskRepository).save(any(Task.class));

// Assert that save was NEVER called (guard methods worked)
verify(taskRepository, never()).save(any());

// Assert delete was called with the specific task object
verify(taskRepository).delete(todoHighTask);
```

`verify()` is the "then" step for side effects. For methods that return void (like `delete`), you can't do `assertThat(result)` — `verify` is the only way to check they were called.

**`any()` vs specific arguments:**
- `any(Task.class)` — called with any Task instance
- `verify(repo).delete(todoHighTask)` — called with this exact object

Use `any()` when you can't control the exact object (service builds it internally). Use the specific object when you want to confirm the right entity was selected.

---

## Part 9 — Test Naming Convention

```
methodName_scenario_expectedOutcome
```

Examples:
- `register_newEmail_savesUserAndReturnsToken` ✅
- `login_wrongPassword_throwsRuntimeException` ✅
- `createTask_viewerRole_throwsForbiddenException` ✅

**Why this convention matters:**
When a test fails, the name appears in the failure report. `testLogin2` tells you nothing. `login_wrongPassword_throwsRuntimeException` tells you exactly what broke and why.

Each test name is a sentence: "login [given wrong password] throws RuntimeException."

---

## Test Coverage Summary

| Service method | Tests |
|---------------|-------|
| `AuthService.register` | success, duplicate email, password hashed correctly |
| `AuthService.login` | success, wrong password, unknown email |
| `AuthService.getProfile` | success, unknown email |
| `TaskService.createTask` | MEMBER success, VIEWER blocked, non-member blocked, project not found |
| `TaskService.getTasks` | no filter, status filter, priority filter, combined filter, VIEWER can read |
| `TaskService.deleteTask` | ADMIN success, MEMBER blocked, task not found |

**Total: 21 tests**

---

## Run Commands

**Run all tests:**
```bash
mvn test
```

**Run only service tests (skip integration test):**
```bash
mvn test -Dtest="AuthServiceTest,TaskServiceTest"
```

**Run a specific test method:**
```bash
mvn test -Dtest="AuthServiceTest#register_duplicateEmail_throwsRuntimeExceptionAndNeverSaves"
```

**In IntelliJ:**
- Right-click `AuthServiceTest.java` → Run 'AuthServiceTest'
- Click the green circle next to any `@Test` method to run just that one
- Green = pass, Red = fail, grey = skipped

---

## Interview Q&A

### Q: What is the difference between a unit test and an integration test?

A unit test tests one class in isolation — all dependencies are mocked, no database, no HTTP, no Spring context. It runs in milliseconds. An integration test starts the real application with real dependencies and a real database, verifying that all the parts work together. Unit tests are for business logic correctness; integration tests are for wiring correctness. We have both: `@ExtendWith(MockitoExtension.class)` for unit tests and `@SpringBootTest` for the context load test.

### Q: What does `@InjectMocks` do?

It creates a real instance of the class under test and injects the `@Mock` objects into its constructor. This mimics Spring's dependency injection without starting the Spring container. If `AuthService` has three constructor parameters (UserRepository, PasswordEncoder, JwtService), `@InjectMocks` creates `new AuthService(mockedRepo, mockedEncoder, mockedJwt)`.

### Q: Why do you test that `save()` is never called after a duplicate email error?

Because checking the exception alone isn't enough. A bug could throw the exception and still call save afterwards if the exception is caught somewhere. `verify(userRepository, never()).save(any())` confirms the early-exit path worked completely — no data was written to the database.

### Q: What is AssertJ and why use it over JUnit's built-in assertions?

AssertJ is a fluent assertion library. The key advantages: (1) better failure messages — `assertThat(actual).isEqualTo(expected)` prints both values clearly; (2) chainable assertions — `assertThat(list).hasSize(2).first().extracting("status").isEqualTo(TODO)`; (3) `assertThatThrownBy()` — test exception type and message in one statement. JUnit's `assertEquals(expected, actual)` flips the argument order from what most people expect, leading to confusing failure messages.

### Q: How do you test stream-based filtering?

Set up the mock to return a fixed list of tasks with different statuses/priorities. Pass a specific filter to the service. Assert that only the matching tasks appear in the result. The test proves the filter predicate is correct independently of any real database query — the filtering logic is pure Java, so a unit test is the perfect tool.

### Q: What is `any()` in Mockito?

`any()` is an argument matcher. `verify(repo).save(any(Task.class))` means "verify that save was called with any Task object." It's used when the service builds the entity internally (we can't control which exact object instance it creates). For more precise checks, use `argThat(t -> t.getTitle().equals("Fix bug"))` — a lambda that inspects the object's state.

---

## What's Next

Phase 11 — Docker & Deployment (Railway).

- `Dockerfile` for the Spring Boot app
- `docker-compose.yml` for local DB + app together
- Deploy to Railway (free tier, PostgreSQL included)
- Environment variables for secrets (JWT key, DB password)
- Deliverable: Public URL — `https://taskflow-api.railway.app/swagger-ui.html`
