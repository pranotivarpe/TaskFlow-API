# Phase 3 — Authentication (JWT + Spring Security)
## Complete Interview-Ready Documentation

---

## What Was Built

| File | Layer | Purpose |
|------|-------|---------|
| `repository/UserRepository.java` | Repository | Queries users from DB by email |
| `dto/request/RegisterRequest.java` | DTO | Shape of the register request body |
| `dto/request/LoginRequest.java` | DTO | Shape of the login request body |
| `dto/response/AuthResponse.java` | DTO | Token + user info returned on auth |
| `dto/response/UserResponse.java` | DTO | Safe user profile (no password hash) |
| `security/JwtService.java` | Security | Generates and validates JWT tokens |
| `security/UserDetailsServiceImpl.java` | Security | Tells Spring Security how to load a user |
| `security/JwtAuthFilter.java` | Security | Reads JWT from every request header |
| `config/SecurityConfig.java` | Config | Replaced: defines what's public vs protected |
| `service/AuthService.java` | Service | Register, login, get profile business logic |
| `controller/AuthController.java` | Controller | HTTP endpoints: /register /login /me |
| `exception/ResourceNotFoundException.java` | Exception | 404 custom exception |
| `exception/GlobalExceptionHandler.java` | Exception | Converts exceptions to clean JSON errors |

---

## The Full Auth Flow — Step by Step

### Registration Flow
```
POST /api/auth/register
        ↓
AuthController.register()        — receives JSON, validates it with @Valid
        ↓
AuthService.register()           — checks email not duplicate, hashes password, saves user
        ↓
UserRepository.save()            — INSERT into users table
        ↓
JwtService.generateToken()       — creates signed JWT
        ↓
Returns: { token, type, id, name, email }
```

### Login Flow
```
POST /api/auth/login
        ↓
AuthController.login()           — receives credentials
        ↓
AuthService.login()              — finds user by email, compares hashed password
        ↓
JwtService.generateToken()       — creates new signed JWT
        ↓
Returns: { token, type, id, name, email }
```

### Protected Endpoint Flow (every request after login)
```
GET /api/auth/me
  Authorization: Bearer eyJhbGc...
        ↓
JwtAuthFilter.doFilterInternal() — intercepts request, reads Authorization header
        ↓
JwtService.extractEmail()        — validates signature, extracts email from token
        ↓
UserDetailsService.loadUserByUsername() — loads user from DB
        ↓
SecurityContextHolder.setAuthentication() — marks request as authenticated
        ↓
AuthController.me()              — authentication.getName() returns the email
        ↓
AuthService.getProfile()         — loads full user from DB
        ↓
Returns: { id, name, email, createdAt }  — no passwordHash exposed
```

---

## Part 1 — UserRepository

```java
@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);
}
```

### `JpaRepository<User, Long>`
Spring Data JPA magic. By extending `JpaRepository`, you get these methods for FREE — no code needed:
- `save(user)` → INSERT or UPDATE
- `findById(id)` → SELECT WHERE id = ?
- `findAll()` → SELECT *
- `delete(user)` → DELETE
- `count()` → SELECT COUNT(*)

`User` is the entity type. `Long` is the ID type.

**Node.js analogy:**
```javascript
// Prisma — you call explicit methods
const user = await prisma.user.findUnique({ where: { id } })

// Spring Data JPA — the repository gives you the same methods
Optional<User> user = userRepository.findById(id);
```

### `findByEmail(String email)`
You wrote zero SQL. Spring Data JPA reads the method name and generates:
```sql
SELECT * FROM users WHERE email = ?
```

This is called **query derivation** — Spring generates queries from method names. Rules:
- `findBy` + field name → WHERE clause
- `findBy` + field1 + `And` + field2 → WHERE field1 = ? AND field2 = ?
- `existsBy` + field → SELECT COUNT(*) ... returns boolean

### `Optional<User>`
In Java, calling `.get()` on a null reference throws `NullPointerException`. `Optional` forces you to handle the "not found" case explicitly:
```java
userRepository.findByEmail(email)
    .orElseThrow(() -> new RuntimeException("User not found"));
// Forces you to decide what happens if empty
```

**Interview answer:** "Optional is a container that may or may not hold a value. It forces explicit null handling and prevents NullPointerException. It's the Java equivalent of TypeScript's optional chaining (user?.email), but at the type level."

---

## Part 2 — DTOs (Data Transfer Objects)

### Why DTOs?

Your `User` entity has a `passwordHash` field. If you return the entity directly from the controller, that hash goes into every JSON response — a security leak.

DTOs are **separate plain classes** that define exactly what goes IN (request) and what comes OUT (response). The entity stays internal to the service layer.

**Node.js analogy:**
```javascript
// TypeScript interfaces for request/response
interface RegisterRequest { name: string; email: string; password: string; }
interface AuthResponse { token: string; name: string; email: string; }
```

### `RegisterRequest.java`
```java
@Data
public class RegisterRequest {
    @NotBlank(message = "Name is required")
    private String name;

    @NotBlank @Email
    private String email;

    @NotBlank @Size(min = 6)
    private String password;
}
```

**`@Data`** on DTOs (not entities): Generates getters, setters, `toString()`, `equals()`, `hashCode()`. Safe here because DTOs don't have JPA relationships, so there's no circular toString risk.

**`@NotBlank`**: Field cannot be null, empty string, or whitespace only. Throws a validation error before the method even executes if violated.

**`@Email`**: Validates email format using regex.

**`@Size(min = 6)`**: String length constraint.

**Where do these run?** The `@Valid` annotation on the controller method triggers all these constraints BEFORE your service code runs. If validation fails, `MethodArgumentNotValidException` is thrown and caught by `GlobalExceptionHandler`.

### `AuthResponse.java`
Returned after successful register or login:
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "type": "Bearer",
  "id": 1,
  "name": "Alice",
  "email": "alice@example.com"
}
```

The frontend stores this token and sends it as `Authorization: Bearer <token>` on every subsequent request.

### `UserResponse.java`
Returned by `/me`. Contains `id, name, email, createdAt` — deliberately excludes `passwordHash`.

**Interview answer:** "DTOs decouple your internal domain model from your API contract. If you change your entity, you don't automatically change your API. If you rename a field in User, the DTO keeps the same name and you add a mapping — your API consumers see no breaking change."

---

## Part 3 — JwtService

JWT (JSON Web Token) is a signed, self-contained token. Structure:
```
Header.Payload.Signature
eyJhbGc...  .  eyJzdWI...  .  SflKxw...
```

Decoded payload example:
```json
{
  "sub": "alice@example.com",
  "userId": 1,
  "name": "Alice",
  "iat": 1736000000,
  "exp": 1736086400
}
```

### `getSigningKey()`
```java
private SecretKey getSigningKey() {
    return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
}
```
Converts the plain-text secret from `application.properties` into a `SecretKey` object that JJWT uses for HMAC-SHA256 signing. The secret must be at least 32 bytes (256 bits) — ours is 64 bytes.

### `generateToken(User user)`
```java
return Jwts.builder()
    .subject(user.getEmail())         // "sub" claim — who is this token for
    .claim("userId", user.getId())    // custom claim — embed the user's DB id
    .claim("name", user.getName())    // custom claim — embed name
    .issuedAt(new Date())             // "iat" — when was it issued
    .expiration(new Date(System.currentTimeMillis() + expiration))  // "exp" — when does it expire
    .signWith(getSigningKey())         // sign with HMAC-SHA256
    .compact();                        // serialize to string
```

**Interview answer:** "JWT generation involves three parts: building the payload (claims), signing it with a secret key using HMAC-SHA256, and serializing it to a Base64URL-encoded string. The signature ensures that if anyone tampers with the payload, validation will fail."

### `isTokenValid(String token, UserDetails userDetails)`
```java
final String email = extractEmail(token);
return email.equals(userDetails.getUsername()) && !isTokenExpired(token);
```
Two checks:
1. The email in the token matches the user we loaded from DB (prevents token substitution attacks)
2. The token is not expired

### `extractClaim()`
```java
Claims claims = Jwts.parser()
    .verifyWith(getSigningKey())
    .build()
    .parseSignedClaims(token)
    .getPayload();
return claimsResolver.apply(claims);
```
Parses and **verifies** the token. If the signature is invalid, JJWT throws `SignatureException`. If expired, it throws `ExpiredJwtException`. These are caught in `JwtAuthFilter`.

---

## Part 4 — UserDetailsServiceImpl

```java
@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + email));

        return User.builder()
                .username(user.getEmail())
                .password(user.getPasswordHash())
                .roles("USER")
                .build();
    }
}
```

### `UserDetailsService` interface
Spring Security's contract for loading users. It has one method: `loadUserByUsername(String username)`. Spring Security calls this automatically when it needs to verify credentials.

In our project, "username" means email — we use email as the unique identifier.

### `UserDetails`
The return type. Spring Security's representation of an authenticated principal. It carries:
- `username` — the identifier (we use email)
- `password` — the HASHED password (Spring compares this internally during authentication)
- `authorities` / `roles` — permissions (we use "ROLE_USER" for all users now; roles like ADMIN/MEMBER come at the org level, not the system level)
- `isEnabled`, `isAccountNonExpired` etc. — all return true by default

### Why not put this in AuthService?
Separation of concerns. `UserDetailsService` is a Spring Security interface — it belongs in the security layer. `AuthService` is your business logic — it belongs in the service layer. Mixing them creates tight coupling between Spring Security internals and your business code.

---

## Part 5 — JwtAuthFilter

This is your `authMiddleware.ts` — but as a Java class in Spring Security's filter chain.

```java
public class JwtAuthFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(request, response, filterChain) {
        // 1. Read Authorization header
        // 2. Extract and validate JWT
        // 3. Load user from DB
        // 4. Set authentication in SecurityContext
        // 5. Pass request to next filter
    }
}
```

### `OncePerRequestFilter`
The base class. Guarantees `doFilterInternal()` is called exactly once per HTTP request — even if the request is forwarded or redirected internally. Without this guarantee, the auth logic could run multiple times.

### The Filter Chain
Spring Security processes requests through a chain of filters. `JwtAuthFilter` is inserted BEFORE `UsernamePasswordAuthenticationFilter` (Spring's default login filter). Order matters — we need to authenticate via JWT before Spring Security's default authentication runs.

```
Request → JwtAuthFilter → UsernamePasswordAuthenticationFilter → Your Controller
```

### `SecurityContextHolder.getContext().setAuthentication(authToken)`
This is how you tell Spring Security "this request is authenticated." The `SecurityContext` is a thread-local — it lives for the duration of one HTTP request. Once set, Spring Security allows the request to reach protected endpoints.

**Node.js analogy:**
```javascript
// Your authMiddleware.ts
const authMiddleware = (req, res, next) => {
    const token = req.headers.authorization?.split(' ')[1];
    const decoded = jwt.verify(token, process.env.JWT_SECRET);
    req.user = decoded;   // ← this is like setAuthentication()
    next();               // ← this is like filterChain.doFilter()
}
```

### Why check `SecurityContextHolder.getContext().getAuthentication() == null`?
If a request goes through multiple filters (e.g., forwarded internally), the authentication might already be set. We don't want to override a valid authentication that was set by an earlier filter.

### Exception handling in the filter
```java
try {
    userEmail = jwtService.extractEmail(jwt);
} catch (Exception e) {
    filterChain.doFilter(request, response);
    return;
}
```
If the token is malformed or expired, JJWT throws an exception. We catch it and let the request continue WITHOUT authentication. Spring Security then sees an unauthenticated request and returns 401 for protected endpoints automatically.

---

## Part 6 — SecurityConfig (Full JWT Version)

```java
http
    .csrf(AbstractHttpConfigurer::disable)
    .authorizeHttpRequests(auth -> auth
        .requestMatchers("/api/auth/**", "/", "/swagger-ui/**", "/api-docs/**").permitAll()
        .anyRequest().authenticated()
    )
    .sessionManagement(session -> session
        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
    )
    .authenticationProvider(authenticationProvider())
    .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
```

### `SessionCreationPolicy.STATELESS`
Tells Spring Security to NEVER create an HTTP session. REST APIs are stateless — every request must carry its own credentials (the JWT). No cookies, no session IDs.

**Interview answer:** "We use STATELESS session management because REST APIs should be stateless — every request is independent. The JWT carries all authentication information, so no server-side session is needed. This also makes the app horizontally scalable — any server instance can handle any request since there's no session state to share."

### `DaoAuthenticationProvider`
Spring Security's standard authentication provider for database-backed user stores. It:
1. Calls `UserDetailsService.loadUserByUsername()` to get the user
2. Compares the provided password with the stored hash using `PasswordEncoder`

### `BCryptPasswordEncoder`
BCrypt is a slow, adaptive hashing algorithm designed specifically for passwords. It adds a random salt and applies the hash function many times (controlled by the "work factor"). Even if two users have the same password, their hashes are different.

```java
// Hashing on register:
passwordEncoder.encode("mypassword123") 
// → "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy"

// Comparing on login:
passwordEncoder.matches("mypassword123", storedHash) → true
```

**Interview answer:** "BCrypt is the industry standard for password hashing. Unlike MD5 or SHA-256, BCrypt is intentionally slow — it's designed to be computationally expensive so brute-force attacks take years. It also includes a salt automatically, so identical passwords produce different hashes."

### `requestMatchers("/api/auth/**").permitAll()`
Any URL starting with `/api/auth/` is publicly accessible without a token. The `**` is a wildcard that matches any path. This is how `/api/auth/register` and `/api/auth/login` are accessible without a token.

`.anyRequest().authenticated()` — everything else requires a valid JWT.

---

## Part 7 — AuthService

### BCrypt password hashing
```java
User user = User.builder()
    .passwordHash(passwordEncoder.encode(request.getPassword()))
    .build();
```
The raw password from the request is NEVER stored. `encode()` produces a BCrypt hash. This hash is what goes into the database.

### Generic error message for login
```java
if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
    throw new RuntimeException("Invalid email or password");
}
```
Notice we say "Invalid email or password" — not "Wrong password" or "Email not found." This is intentional security practice. If we said "email not found," attackers could enumerate valid emails by checking which emails return "wrong password" vs "email not found."

---

## Part 8 — AuthController

```java
@PostMapping("/register")
public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
}
```

### `@Valid`
Triggers Bean Validation on the `@RequestBody`. If any `@NotBlank`, `@Email`, `@Size` constraints fail, Spring throws `MethodArgumentNotValidException` BEFORE calling `authService.register()`.

### `@RequestBody`
Deserializes the JSON request body into the Java object. Jackson (bundled with Spring Boot) handles JSON → Java mapping automatically.

### `HttpStatus.CREATED` (201)
Register returns 201, not 200. REST convention:
- `200 OK` — request succeeded, existing resource returned
- `201 Created` — request succeeded, NEW resource was created

### `Authentication authentication` parameter in `/me`
Spring MVC automatically injects the current request's `Authentication` object from `SecurityContextHolder`. It's populated by `JwtAuthFilter` earlier in the request lifecycle. `authentication.getName()` returns the username — which in our case is the email.

---

## Part 9 — GlobalExceptionHandler

```java
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorResponse> handleRuntime(RuntimeException ex) { ... }
}
```

### `@RestControllerAdvice`
A global interceptor for all controllers. When any controller throws an exception, instead of Spring returning a raw stack trace (ugly, exposes internals), this class catches it and returns a clean JSON response.

**Without it:**
```json
{ "timestamp": "2024-01-15...", "status": 500, "error": "Internal Server Error", "path": "/api/auth/register" }
```

**With it:**
```json
{ "status": 400, "message": "Email is already registered", "timestamp": "2024-01-15T10:30:00" }
```

### `@ExceptionHandler`
Maps a specific exception type to a handler method. Spring calls the most specific handler — `ResourceNotFoundException` (a subclass of RuntimeException) will be caught by its own handler, not the generic `RuntimeException` one.

### Validation error format
When `@Valid` fails, we return a different shape:
```json
{
  "status": 400,
  "errors": {
    "email": "Must be a valid email address",
    "password": "Password must be at least 6 characters"
  },
  "timestamp": "..."
}
```
The `errors` map tells the frontend exactly which fields failed and why.

---

## Postman Testing Guide

### 1. Register a user
```
POST http://localhost:8080/api/auth/register
Content-Type: application/json

{
  "name": "Alice",
  "email": "alice@example.com",
  "password": "secret123"
}
```
Expected: `201 Created`
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "type": "Bearer",
  "id": 1,
  "name": "Alice",
  "email": "alice@example.com"
}
```

### 2. Login
```
POST http://localhost:8080/api/auth/login
Content-Type: application/json

{
  "email": "alice@example.com",
  "password": "secret123"
}
```
Expected: `200 OK` with same shape as register.

### 3. Get profile (protected)
```
GET http://localhost:8080/api/auth/me
Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...
```
Expected: `200 OK`
```json
{
  "id": 1,
  "name": "Alice",
  "email": "alice@example.com",
  "createdAt": "2024-01-15T10:30:00"
}
```

### 4. Test validation
```
POST http://localhost:8080/api/auth/register
{ "name": "", "email": "notanemail", "password": "123" }
```
Expected: `400 Bad Request`
```json
{
  "status": 400,
  "errors": {
    "name": "Name is required",
    "email": "Must be a valid email address",
    "password": "Password must be at least 6 characters"
  }
}
```

### 5. Test without token
```
GET http://localhost:8080/api/auth/me
(no Authorization header)
```
Expected: `401 Unauthorized`

---

## Interview Q&A — Master These

### Q: What is JWT? How does it work?
JWT (JSON Web Token) is a self-contained token with three parts: header (algorithm), payload (claims), and signature. The server creates a token by signing the payload with a secret key. On subsequent requests, the server re-signs what it receives and compares with the signature — if they match, the token is genuine. No database lookup needed to validate a token.

### Q: What is the difference between authentication and authorization?
Authentication = "Who are you?" (verify identity). Authorization = "What can you do?" (check permissions). JWT handles authentication. Role-based access control (ADMIN/MEMBER/VIEWER) handles authorization — implemented in Phase 4+.

### Q: Why JWT over session-based auth?
Sessions store state on the server (a session table or Redis). JWT is stateless — the token itself carries all needed information. For microservices or horizontally scaled systems, statelessness means any server can validate any token without shared session storage.

### Q: What is BCrypt and why not MD5/SHA-256?
BCrypt is an adaptive password hashing function. MD5 and SHA-256 are fast — which is good for file hashing but bad for passwords (attackers can hash billions of guesses per second). BCrypt is intentionally slow and includes a configurable work factor. Also adds automatic salt, so identical passwords hash differently.

### Q: What is `@RequiredArgsConstructor`?
A Lombok annotation that generates a constructor for all `final` fields. This enables constructor-based dependency injection — the Spring-recommended approach. Spring sees the constructor and knows what beans to inject. This is cleaner than `@Autowired` field injection because dependencies are explicit and the class can be instantiated in tests without the Spring container.

### Q: What is the SecurityContext?
A thread-local storage per HTTP request. When `JwtAuthFilter` authenticates a request, it stores the authentication in `SecurityContextHolder.getContext()`. Any code in that request's thread can access `SecurityContextHolder.getContext().getAuthentication()` to get the current user. Spring MVC automatically injects this as the `Authentication` parameter in controller methods.

### Q: What does STATELESS session mean?
`SessionCreationPolicy.STATELESS` tells Spring Security to never create or use an HTTP session. Every request is independent and must carry a JWT. This is required for REST APIs — session-based auth uses cookies which don't work across domains and create server-side state.

### Q: Why use `Optional<User>` instead of returning null?
`Optional` makes null-safety explicit at the type level. You cannot accidentally call methods on an empty Optional — you must handle the empty case with `.orElseThrow()` or `.orElse()`. This eliminates `NullPointerException` bugs that are common with nullable return types.

---

## Files Created in Phase 3

| File | Key Concept |
|------|------------|
| `repository/UserRepository.java` | Spring Data JPA query derivation |
| `dto/request/RegisterRequest.java` | Bean Validation (@NotBlank, @Email) |
| `dto/request/LoginRequest.java` | Input validation |
| `dto/response/AuthResponse.java` | API contract, hides internals |
| `dto/response/UserResponse.java` | Safe profile response |
| `security/JwtService.java` | HMAC-SHA256 signing, JJWT 0.12.x API |
| `security/UserDetailsServiceImpl.java` | Spring Security user loading contract |
| `security/JwtAuthFilter.java` | Per-request JWT validation (authMiddleware equivalent) |
| `config/SecurityConfig.java` | STATELESS, permit-list, BCrypt, filter order |
| `service/AuthService.java` | BCrypt hashing, register/login logic |
| `controller/AuthController.java` | @Valid, HTTP status codes, Authentication injection |
| `exception/ResourceNotFoundException.java` | Custom 404 exception |
| `exception/GlobalExceptionHandler.java` | @RestControllerAdvice, clean JSON errors |
