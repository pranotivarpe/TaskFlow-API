# Phase 1 — Environment Setup & Project Scaffold
## Complete Interview-Ready Documentation

---

## What Was Built in This Phase

By the end of Phase 1, you have:
- A fully structured Spring Boot Maven project
- PostgreSQL running inside a Docker container
- The app connecting to that database on startup
- A live health endpoint at `http://localhost:8080/` returning `{ "status": "UP" }`
- A temporary security config that lets all requests through (replaced in Phase 3)

---

## Step 1 — Install JDK 21

### What is it?
JDK stands for **Java Development Kit**. It contains:
- `java` — the runtime that executes your compiled code
- `javac` — the compiler that turns your `.java` files into `.class` bytecode
- Standard libraries (like `java.util`, `java.time`, etc.)

### Node.js Analogy
Installing the JDK is exactly like installing Node.js. Without `node`, you can't run `.js` files. Without `java`, you can't run `.java` files.

### Why JDK 21 specifically?
Java releases a new version every 6 months. But only some versions are **LTS** (Long Term Support) — meaning they receive security patches for years. Java 21 is the current LTS. Always use LTS for production projects. (Same reason you'd use Node 20 LTS over Node 22 experimental.)

### Download
From `https://adoptium.net` — choose **Temurin 21 LTS**. Adoptium is the free, open-source distribution maintained by the Eclipse Foundation.

### Verify installation
```bash
java -version
# Should print: openjdk version "21.x.x"

javac -version
# Should print: javac 21.x.x
```

---

## Step 2 — Install IntelliJ IDEA Community Edition

### What is it?
An **IDE** (Integrated Development Environment) — a code editor with built-in tools for Java, Maven, debugging, database connections, and Git.

### Why IntelliJ over VS Code?
VS Code is a general-purpose text editor with plugins. IntelliJ is purpose-built for Java. It understands Spring Boot annotations, auto-completes JPA queries, detects Spring bean configuration errors, and handles Maven entirely without you needing to run commands manually.

Every professional Java developer at companies like Google, Amazon, Infosys, and Razorpay uses IntelliJ.

### Download
From `https://www.jetbrains.com/idea/download` — choose **Community Edition** (free). The Community edition is sufficient for everything in this project.

---

## Step 3 — Install Docker Desktop

### What is Docker?
Docker runs applications inside **containers** — isolated, lightweight environments that bundle the application and all its dependencies.

### Why use Docker for PostgreSQL?
Without Docker, you'd have to:
1. Download PostgreSQL installer
2. Run it — it creates a system service, adds PATH entries, sets up config files
3. Manually create a database, user, and password
4. If you mess up a config, it's hard to reset

With Docker:
```bash
docker compose up -d
```
That single command downloads PostgreSQL, creates the database, user, and password — all configured exactly as specified in `docker-compose.yml`. Delete the container and start again cleanly anytime.

### Node.js Analogy
You know how your CollabSpace project needed PostgreSQL and Redis running locally? You started each manually. Docker Compose would have started both with ONE command — and they'd be isolated from your system so nothing clashes.

---

## Step 4 — Project Structure (Maven Layout)

When you open the project in IntelliJ, this is what you see:

```
taskflow-api/
├── src/
│   ├── main/
│   │   ├── java/com/taskflow/     ← All your application code lives here
│   │   └── resources/
│   │       └── application.properties  ← Configuration (like .env)
│   └── test/
│       └── java/com/taskflow/     ← All test code lives here
├── docker-compose.yml             ← Starts PostgreSQL
├── pom.xml                        ← Dependency list (like package.json)
└── .gitignore
```

### Why this folder structure?
This is the **Maven Standard Directory Layout** — a universal convention that every Java project follows. Maven expects source code at `src/main/java` and tests at `src/test/java`. IntelliJ automatically recognizes this structure and color-codes the folders:
- Blue = source root (production code)
- Green = test root (test code)
- Gray = resources

---

## Step 5 — pom.xml Explained

`pom.xml` is the **Project Object Model** file. It is Maven's equivalent of `package.json`.

### Node.js → Maven Analogy
```
package.json         →  pom.xml
npm install          →  mvn install  (downloads all dependencies)
npm run dev          →  mvn spring-boot:run
npm run build        →  mvn package  (creates a runnable .jar file)
node_modules/        →  ~/.m2/repository/  (downloaded jars stored here)
```

### Key sections explained

#### `<parent>` — The Spring Boot BOM
```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.4.1</version>
</parent>
```
**What it does:** Inherits a pre-tested, compatible set of dependency versions from Spring Boot. You don't need to specify versions for most Spring dependencies — the parent BOM handles that.

**Interview answer:** "The parent POM is a BOM — Bill of Materials. It ensures all Spring Boot dependencies use compatible versions so you never get classpath conflicts."

#### `<properties>` — Java Version
```xml
<properties>
    <java.version>21</java.version>
</properties>
```
Tells Maven to compile your source code targeting Java 21.

#### Dependencies — Full Breakdown

| Dependency | What it does | Node.js equivalent |
|---|---|---|
| `spring-boot-starter-web` | Embeds Tomcat, handles HTTP, enables `@RestController` | Express.js |
| `spring-boot-starter-security` | Auth framework, JWT filter chain, password encoding | `jsonwebtoken` + custom middleware |
| `spring-boot-starter-data-jpa` | ORM — maps classes to DB tables, writes SQL for you | Prisma ORM |
| `spring-boot-starter-validation` | Input validation (`@NotBlank`, `@Email`, etc.) | `express-validator` |
| `spring-boot-devtools` | Auto-restarts app on code change | `nodemon` |
| `postgresql` | JDBC driver — lets Java connect to PostgreSQL | `pg` npm package |
| `lombok` | Generates boilerplate (getters, setters, constructors) | TypeScript interfaces (removes manual typing) |
| `jjwt-api` + `jjwt-impl` + `jjwt-jackson` | JWT token generation and validation | `jsonwebtoken` npm package |
| `springdoc-openapi-starter-webmvc-ui` | Auto-generates Swagger UI docs | No direct equivalent |
| `spring-boot-starter-test` | JUnit 5 + Mockito + MockMvc bundled | `mocha` + `sinon` + `supertest` |

#### Why is JJWT split into 3 artifacts?
```xml
jjwt-api       ← The interface (compile-time, your code references this)
jjwt-impl      ← The implementation (runtime only, loaded by Java's service loader)
jjwt-jackson   ← JSON support for JWT claims (runtime only)
```
This is the **API/Implementation separation** pattern. Your code only depends on the interface (`jjwt-api`). The implementation is loaded at runtime via Java's ServiceLoader. This means you could swap `jjwt-impl` for a different implementation without changing any of your code.

**Interview answer:** "We separate API from implementation for loose coupling. At compile time your code references only the interface. At runtime Java's ServiceLoader discovers the implementation. This is the same principle behind JDBC — your code uses `java.sql.Connection`, not `org.postgresql.jdbc.PgConnection` directly."

#### `<scope>runtime</scope>` vs compile (default)
- **compile** (default): Available at compile time AND runtime
- **runtime**: Only loaded at runtime, not visible to your source code
- **test**: Only available when running tests, not in production JAR

PostgreSQL driver uses `runtime` because your code never directly imports `org.postgresql` — it uses the standard `javax.sql.DataSource` interface. The driver is discovered automatically at runtime.

---

## Step 6 — docker-compose.yml Explained

```yaml
version: '3.8'

services:
  postgres:
    image: postgres:15-alpine        # Which Docker image to use
    container_name: taskflow-postgres # Name of the container
    environment:
      POSTGRES_DB: taskflow           # Creates database named 'taskflow'
      POSTGRES_USER: taskflow_user    # Creates this user
      POSTGRES_PASSWORD: taskflow_pass # Sets this password
    ports:
      - "5432:5432"                   # host:container — exposes port to your machine
    volumes:
      - postgres_data:/var/lib/postgresql/data  # Persists data between restarts
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U taskflow_user -d taskflow"]
      interval: 10s
      timeout: 5s
      retries: 5
```

### Key concepts

**`image: postgres:15-alpine`**
Docker Hub image. `15` is the PostgreSQL version. `alpine` is a minimal Linux distribution — smaller image size (~70MB vs ~350MB for the full image). Alpine is commonly used in production for its small footprint.

**`ports: "5432:5432"`**
Format is `HOST_PORT:CONTAINER_PORT`. The container has its own network. Port mapping exposes the container's port 5432 to your Mac's port 5432. This is how your Spring Boot app (running on your Mac) connects to PostgreSQL (running inside the container).

**`volumes: postgres_data:/var/lib/postgresql/data`**
Containers are stateless — all data is lost when a container stops. Volumes solve this by mounting a persistent storage location. `/var/lib/postgresql/data` is where PostgreSQL stores its database files inside the container. The volume `postgres_data` persists on your Mac even if the container is deleted.

**`healthcheck`**
`pg_isready` is a PostgreSQL utility that checks if the server is ready to accept connections. The healthcheck prevents other services (when added later) from starting before the database is ready.

### Commands you'll use
```bash
docker compose up -d          # Start PostgreSQL in background (-d = detached)
docker compose down           # Stop and remove containers
docker compose down -v        # Stop + remove containers AND delete volume data (fresh start)
docker ps                     # List running containers
docker logs taskflow-postgres # View PostgreSQL logs
```

---

## Step 7 — application.properties Explained

This is your `.env` equivalent — all configuration lives here, NOT hardcoded in Java code.

```properties
server.port=8080
```
Starts the embedded Tomcat server on port 8080. Change this to 3000, 9090, etc. — no code changes needed.

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/taskflow
spring.datasource.username=taskflow_user
spring.datasource.password=taskflow_pass
spring.datasource.driver-class-name=org.postgresql.Driver
```
**JDBC URL format:** `jdbc:DATABASE_TYPE://HOST:PORT/DATABASE_NAME`
- `jdbc` — Java Database Connectivity (the standard interface)
- `postgresql` — the driver type
- `localhost:5432` — your Docker container exposed on this port
- `taskflow` — the database name (matches `POSTGRES_DB` in docker-compose)

```properties
spring.jpa.hibernate.ddl-auto=update
```
Controls what Hibernate does to the database schema at startup:
- `none` — do nothing
- `validate` — check that tables match your entities, crash if not (production)
- `update` — create tables that don't exist, alter existing ones to match entities (development)
- `create` — drop all tables and recreate (dangerous — loses all data)
- `create-drop` — create on start, drop on shutdown (useful for tests)

We use `update` during development so Hibernate automatically creates tables when we add entities in Phase 2.

**Interview answer:** "In development we use `ddl-auto=update` so Hibernate manages the schema. In production we set it to `validate` and manage migrations with Flyway or Liquibase so we have full control over every schema change."

```properties
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.format_sql=true
```
Prints every SQL query Hibernate runs to your console. Invaluable for debugging ORM issues. Disable in production.

```properties
jwt.secret=5367566B59703373...
jwt.expiration=86400000
```
Custom properties (not built-in Spring). Our `JwtService` (Phase 3) will read these using `@Value("${jwt.secret}")`. `86400000` milliseconds = 24 hours. The secret is a hex-encoded 256-bit key — required for the HS256 signing algorithm.

---

## Step 8 — Main Application Class

```java
@SpringBootApplication
public class TaskflowApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(TaskflowApiApplication.class, args);
    }
}
```

### `@SpringBootApplication`
This single annotation does THREE things:
1. `@SpringBootConfiguration` — marks this class as a Spring configuration class
2. `@EnableAutoConfiguration` — tells Spring Boot to auto-configure based on what's on the classpath (sees `spring-boot-starter-web` → starts Tomcat; sees `spring-boot-starter-data-jpa` → configures Hibernate)
3. `@ComponentScan` — scans this package (`com.taskflow`) and all sub-packages for `@Component`, `@Service`, `@Repository`, `@Controller` annotated classes

**Interview answer:** "@SpringBootApplication is a meta-annotation — a shortcut for three annotations combined. The most important part is @EnableAutoConfiguration which is Spring Boot's magic — it reads what's on the classpath and automatically configures beans. For example, if it sees the PostgreSQL driver and datasource properties, it automatically creates a DataSource bean. You don't wire anything manually."

### `SpringApplication.run()`
This is the entry point. It:
1. Creates the Spring Application Context (the IoC container)
2. Starts embedded Tomcat
3. Loads all beans (scanned components)
4. Connects to the database

---

## Step 9 — Temporary SecurityConfig

```java
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .anyRequest().permitAll()
            );
        return http.build();
    }
}
```

### Why do we need this at all in Phase 1?
When `spring-boot-starter-security` is on the classpath, Spring Security activates with a **secure-by-default** posture. Every endpoint requires authentication. Without our config, hitting `http://localhost:8080/` would return a login page (302 redirect) or 401.

We add this temporary config to say "permit everything for now." It gets completely replaced in Phase 3 with JWT-based security.

### `@Configuration`
Marks this class as a source of Spring beans (methods annotated with `@Bean`). When Spring Boot starts, it reads all `@Configuration` classes and registers the beans they define.

### `@EnableWebSecurity`
Activates Spring Security's web security support. Without this, Spring Security's defaults kick in instead of our custom config.

### `@Bean`
Registers the return value of this method as a managed Spring bean. Spring Boot then uses this `SecurityFilterChain` instead of the default one. This is Dependency Injection — you declare what you want, Spring wires it.

### `csrf().disable()`
CSRF (Cross-Site Request Forgery) protection is enabled by default in Spring Security. It's designed for traditional server-rendered HTML apps (where the browser makes requests on behalf of a logged-in user). For REST APIs with JWT, CSRF is not needed — JWT itself is the proof of identity. Leaving CSRF enabled would cause POST/PUT/DELETE requests from Postman to be rejected with 403.

### `.anyRequest().permitAll()`
Allows all HTTP requests without authentication. This is our "open door" for Phase 1 only.

---

## Step 10 — HealthController

```java
@RestController
public class HealthController {

    @GetMapping("/")
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok(Map.of(
            "status", "UP",
            "service", "TaskFlow API",
            "version", "1.0.0",
            "timestamp", LocalDateTime.now().toString()
        ));
    }
}
```

### `@RestController`
Combines two annotations:
1. `@Controller` — marks this class as a Spring MVC controller (handles HTTP)
2. `@ResponseBody` — serializes the return value to JSON automatically

Without `@RestController` you'd need `@Controller` + `@ResponseBody` on every method.

**Node.js analogy:** `@RestController` is like defining an Express router. `@GetMapping("/")` is like `router.get("/", ...)`.

### `@GetMapping("/")`
Maps HTTP GET requests to the `/` path to this method.
The `@GetMapping` family:
- `@GetMapping` → HTTP GET
- `@PostMapping` → HTTP POST
- `@PutMapping` → HTTP PUT
- `@DeleteMapping` → HTTP DELETE
- `@PatchMapping` → HTTP PATCH

### `ResponseEntity<T>`
A wrapper for your HTTP response that lets you control both the body AND the status code and headers.

```java
ResponseEntity.ok(body)          // 200 OK with body
ResponseEntity.created(uri)      // 201 Created
ResponseEntity.noContent()       // 204 No Content
ResponseEntity.notFound()        // 404 Not Found
ResponseEntity.status(403).build() // Any status code
```

**Interview answer:** "ResponseEntity gives you full control over the HTTP response. Using it instead of returning the object directly lets you set custom status codes, headers, and optionally a body — which is important for REST API design (201 on create, 204 on delete, etc.)."

### `Map.of()`
Creates an immutable Map (Java 9+). The key-value pairs become the JSON response:
```json
{
  "status": "UP",
  "service": "TaskFlow API",
  "version": "1.0.0",
  "timestamp": "2024-01-15T10:30:00"
}
```

---

## How to Run Phase 1

### Step 1: Start PostgreSQL
```bash
cd "/Users/pradhanvarpe/Desktop/Project -new"
docker compose up -d
```
Wait for it to say "healthy":
```bash
docker ps
# Should show: taskflow-postgres ... healthy
```

### Step 2: Open in IntelliJ
1. Open IntelliJ IDEA
2. File → Open → select the `Project -new` folder
3. IntelliJ will detect the `pom.xml` and import it as a Maven project
4. Wait for Maven to download dependencies (first time takes 2-5 minutes)
5. Enable Lombok: File → Settings → Plugins → search "Lombok" → Install → Restart

### Step 3: Run the application
1. Find `TaskflowApiApplication.java` in the project tree
2. Right-click → Run 'TaskflowApiApplication'
3. Watch the console — look for:
   ```
   Started TaskflowApiApplication in X.XXX seconds
   ```

### Step 4: Verify
Open your browser or Postman:
```
GET http://localhost:8080/
```
Expected response:
```json
{
  "status": "UP",
  "service": "TaskFlow API",
  "version": "1.0.0",
  "timestamp": "2024-01-15T10:30:00.123456"
}
```

---

## Core Concepts Summary — Interview Ready

### Q: What is Spring Boot?
Spring Boot is an opinionated framework built on top of the Spring Framework. It uses auto-configuration to set up beans based on what's on the classpath, eliminating most XML and manual configuration. The key principle is "convention over configuration."

### Q: What is the difference between Spring and Spring Boot?
Spring is the core framework — it provides Dependency Injection, AOP, Data, Security, etc. Spring Boot is a layer on top of Spring that auto-configures everything based on your dependencies. Spring Boot also embeds a web server (Tomcat) inside your JAR so you don't deploy to a separate server.

### Q: What is Maven?
Maven is a build tool and dependency manager for Java. `pom.xml` lists your dependencies. Running `mvn package` compiles code, runs tests, and packages everything into a `.jar` file. `pom.xml` is to Java what `package.json` is to Node.js.

### Q: What is a JAR file?
JAR stands for Java ARchive. It's a ZIP file containing compiled `.class` files and resources. `mvn package` produces a "fat JAR" (also called uber JAR) that includes your code AND all dependencies — so you can run it anywhere Java is installed with `java -jar taskflow-api.jar`.

### Q: What is Docker and why use it?
Docker containerizes applications. Instead of requiring PostgreSQL installed on every machine, you define the environment in `docker-compose.yml` and Docker runs it identically everywhere. This eliminates "works on my machine" problems.

### Q: What is Dependency Injection?
Spring manages object creation and wiring. Instead of `new UserService()`, Spring creates and injects the `UserService` wherever it's needed. You declare what you need (via constructor parameters or `@Autowired`), Spring provides it. This decouples components and makes them individually testable.

### Q: What is the IoC Container?
IoC stands for Inversion of Control. Normally your code controls object creation. With IoC, the framework (Spring) controls it — you declare dependencies, Spring creates and injects them. The Spring Application Context IS the IoC container. It holds all your beans and manages their lifecycle.

### Q: Why disable CSRF for a REST API?
CSRF attacks work by tricking a browser into making authenticated requests to your server using the user's session cookie. JWT-based REST APIs don't use session cookies — the client explicitly includes the JWT in every request header. Without cookie-based sessions, CSRF attacks are not possible, so CSRF protection is unnecessary.

### Q: What is `ddl-auto=update`?
A Hibernate setting that controls schema management. `update` means: on startup, compare the database schema with your entity classes. Create tables that don't exist, add columns that are missing. It never deletes columns or tables (safe for development). In production, use `validate` and manage migrations with Flyway.

---

## Files Created in Phase 1

| File | Purpose |
|------|---------|
| `pom.xml` | All dependencies — Maven reads this to download everything |
| `TaskflowApiApplication.java` | Entry point — starts Spring and Tomcat |
| `config/SecurityConfig.java` | Temporary: permits all requests (replaced in Phase 3) |
| `controller/HealthController.java` | GET `/` — proves the app is running |
| `resources/application.properties` | Configuration: DB URL, JWT secret, port |
| `docker-compose.yml` | Starts PostgreSQL in a Docker container |
| `.gitignore` | Excludes build artifacts and secrets from Git |
| `TaskflowApiApplicationTests.java` | Context load test — verifies all beans configure correctly |

---

## What's Next — Phase 2

In Phase 2 we create the **Entity layer** — Java classes that map to database tables. We'll write:
- Enums: `Role`, `Priority`, `TaskStatus`
- Entities: `User`, `Organization`, `OrgMember`, `Project`, `Task`, `Comment`
- JPA annotations: `@Entity`, `@Table`, `@Column`, `@ManyToOne`, `@OneToMany`

When Phase 2 is done, Hibernate will automatically create all 6 database tables the first time the app starts.
