# Phase 2 — Database Layer: Entities & Enums
## Complete Interview-Ready Documentation

---

## What Was Built in This Phase

9 files created inside `src/main/java/com/taskflow/entity/`:

| File | Type | Maps to DB table |
|------|------|-----------------|
| `Role.java` | Enum | — |
| `Priority.java` | Enum | — |
| `TaskStatus.java` | Enum | — |
| `User.java` | Entity | `users` |
| `Organization.java` | Entity | `organizations` |
| `OrgMember.java` | Entity | `org_members` |
| `Project.java` | Entity | `projects` |
| `Task.java` | Entity | `tasks` |
| `Comment.java` | Entity | `comments` |

When the app starts, Hibernate reads these classes and **automatically creates all 6 tables** in PostgreSQL. You wrote zero SQL.

---

## The Big Picture — What Is an Entity?

An **Entity** is a Java class that maps directly to a database table.

```
Java class  →  Database table
Field       →  Column
Instance    →  Row
```

**Prisma analogy:**
```
// Prisma (Node.js)
model User {
  id    Int    @id @default(autoincrement())
  name  String
  email String @unique
}

// JPA equivalent (Java)
@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    @Column(unique = true)
    private String email;
}
```

The concept is identical — you define the shape of data in code, the ORM creates and manages the table.

---

## Part 1 — Enums

### What is an Enum?
An enum (enumeration) is a type with a fixed set of named constants. Instead of storing raw strings like "ADMIN" or "HIGH" in your database (where a typo could store "ADMN" and break everything), you define the valid values once in code, and the compiler enforces them everywhere.

### Role.java
```java
public enum Role {
    ADMIN,   // Full control — create/delete org, invite/remove members
    MEMBER,  // Can create tasks, comment, update task status
    VIEWER   // Read-only — can see everything, change nothing
}
```

**Where it's used:** The `OrgMember` entity has a `Role role` field. When a user is added to an organization, they get one of these three roles.

**Interview question:** "Why use an enum instead of a String column?"
**Answer:** "Type safety. With String, someone could accidentally store 'ADMN' or 'admin' and the comparison would fail silently. With enum, the compiler rejects any value not in the list. The database stores 'ADMIN', 'MEMBER', or 'VIEWER' — nothing else is possible."

### Priority.java
```java
public enum Priority {
    LOW, MEDIUM, HIGH, CRITICAL
}
```
Used in the `Task` entity. Tells users how urgent a task is.

### TaskStatus.java
```java
public enum TaskStatus {
    TODO,        // Not started
    IN_PROGRESS, // Being worked on
    IN_REVIEW,   // Submitted for review
    DONE         // Completed
}
```
This models the lifecycle of a task — like a Jira ticket moving across the board.

---

## Part 2 — Core JPA Annotations

Before looking at each entity, understand these 7 annotations that appear everywhere.

### `@Entity`
Tells Hibernate: "This class represents a database table."
Without this annotation, Hibernate ignores the class entirely.

### `@Table(name = "users")`
Specifies the exact table name. Without it, Hibernate uses the class name — which would create a table called `user`, which is a **reserved SQL keyword** in PostgreSQL and would cause errors. Always name your tables explicitly.

### `@Id`
Marks the primary key field. Every entity must have exactly one `@Id`.

### `@GeneratedValue(strategy = GenerationType.IDENTITY)`
Tells Hibernate to let the database generate the ID automatically (like `SERIAL` or `BIGSERIAL` in PostgreSQL, or `AUTO_INCREMENT` in MySQL).

`GenerationType.IDENTITY` means: "use the database's built-in auto-increment mechanism." This is the most efficient strategy for PostgreSQL.

**Interview answer:** "GenerationType.IDENTITY delegates ID generation to the database. The database increments a counter for each insert. This is efficient because no extra query is needed — PostgreSQL returns the generated ID in the same INSERT response."

### `@Column(nullable = false, unique = true)`
Maps a field to a column. Parameters:
- `name` — custom column name (overrides Hibernate's default snake_case conversion)
- `nullable = false` → `NOT NULL` constraint in the database
- `unique = true` → `UNIQUE` constraint in the database
- `columnDefinition = "TEXT"` → uses PostgreSQL's unlimited TEXT type instead of VARCHAR(255)
- `updatable = false` → this column can only be written on INSERT, never on UPDATE

### `@PrePersist`
A JPA lifecycle callback. The annotated method runs **automatically before every INSERT**. We use it to set `createdAt` to the current timestamp — you never need to set it manually.

```java
@PrePersist
protected void onCreate() {
    createdAt = LocalDateTime.now();
}
```

### `@PreUpdate`
Same idea, but runs before every UPDATE. Used in `Task` to auto-update `updatedAt` whenever any field changes.

---

## Part 3 — Lombok Annotations

We use these on every entity to avoid writing 50+ lines of boilerplate.

### `@Getter` and `@Setter`
Generates `getId()`, `setId()`, `getName()`, `setName()` etc. for every field.

Without Lombok:
```java
public Long getId() { return id; }
public void setId(Long id) { this.id = id; }
public String getName() { return name; }
// ... 20 more methods
```

With Lombok:
```java
@Getter
@Setter
// Done. Lombok generates all of them at compile time.
```

### `@Builder`
Generates the Builder pattern — a clean way to create objects with many fields:
```java
User user = User.builder()
    .name("Alice")
    .email("alice@example.com")
    .passwordHash("$2b$...")
    .build();
```
Without `@Builder`, you'd need to write all this infrastructure yourself or use an ugly constructor call.

**Interview answer:** "Builder pattern is useful when a class has many optional fields. Instead of a constructor with 10 parameters (where you might mix up the order), you set only what you need by name and call .build()."

### `@NoArgsConstructor`
Generates `public User() {}` — a constructor with no arguments.
**This is required by JPA.** Hibernate creates entity instances by calling the no-args constructor and then setting each field via reflection. Without this, Hibernate cannot create entity instances and will throw an error.

### `@AllArgsConstructor`
Generates a constructor with ALL fields as parameters.
**Required by `@Builder`.** When `@Builder` and `@NoArgsConstructor` are combined, Lombok needs `@AllArgsConstructor` to generate the builder's internal constructor.

**Why not use `@Data`?**
`@Data` combines `@Getter + @Setter + @ToString + @EqualsAndHashCode`. The problem: `@ToString` and `@EqualsAndHashCode` in JPA entities can cause:
1. `StackOverflowError` — if two entities reference each other, toString keeps calling itself forever
2. Unexpected database queries — calling equals() on a lazy-loaded field triggers a SELECT

We use `@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor` explicitly to avoid these JPA pitfalls.

---

## Part 4 — Relationships

This is the most important concept in database mapping.

### `@ManyToOne` — "Many of me belong to one of them"

```java
// In Organization.java
@ManyToOne(fetch = FetchType.LAZY)
@JoinColumn(name = "owner_id", nullable = false)
private User owner;
```

**What this means:** Many organizations can have the same owner. One user can own many organizations. This creates a foreign key column `owner_id` in the `organizations` table that references `users.id`.

**SQL equivalent:**
```sql
ALTER TABLE organizations 
ADD COLUMN owner_id BIGINT NOT NULL REFERENCES users(id);
```

**Prisma equivalent:**
```prisma
model Organization {
  owner   User @relation(fields: [ownerId], references: [id])
  ownerId Int
}
```

### `@JoinColumn(name = "owner_id")`
Names the foreign key column. Without this, Hibernate generates `owner_id` automatically (it appends `_id` to the field name), but being explicit makes the schema predictable.

### `fetch = FetchType.LAZY` — The Most Important Performance Decision

When you load an `Organization` from the database, should Hibernate also immediately load the `User` (owner) data? 

- `FetchType.EAGER` — Yes, load the related entity immediately. Causes N+1 query problems.
- `FetchType.LAZY` — No, only load the related entity when you actually access it.

**Always use LAZY for @ManyToOne.** Here's why with an example:
```java
// If EAGER: loading 100 organizations fires 101 queries
// 1 query for organizations + 1 query per organization for the owner

// If LAZY: loading 100 organizations fires 1 query
// The owner is only loaded when you call organization.getOwner()
```

**Interview answer:** "We use FetchType.LAZY to prevent the N+1 query problem. With EAGER, loading a list of 100 tasks would trigger 100 additional queries for each task's project, 100 for each task's assignee, etc. LAZY loads related entities on demand — only when you call the getter."

### `@UniqueConstraint` in OrgMember

```java
@Table(
    name = "org_members",
    uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "org_id"})
)
```

This creates a **composite unique constraint** — a user can only be a member of the same organization once. Without this, you could accidentally insert the same user into the same org twice with different roles.

**SQL equivalent:**
```sql
ALTER TABLE org_members ADD CONSTRAINT unique_user_org UNIQUE (user_id, org_id);
```

---

## Part 5 — Each Entity Explained

### User.java → `users` table

```
id           BIGSERIAL PRIMARY KEY
name         VARCHAR(255) NOT NULL
email        VARCHAR(255) NOT NULL UNIQUE
password_hash VARCHAR(255) NOT NULL
created_at   TIMESTAMP
```

**Why `password_hash` not `password`?**
We never store passwords in plain text. BCrypt (added in Phase 3) hashes the password — the result is a 60-character string like `$2b$10$...`. The field name `passwordHash` reflects what's actually stored.

**Why `@Column(name = "password_hash")`?**
Spring Boot's default Hibernate naming strategy converts `passwordHash` to `password_hash` automatically. We add the explicit `@Column` annotation anyway — explicit is better than relying on implicit behavior when it comes to database column names.

### Organization.java → `organizations` table

```
id         BIGSERIAL PRIMARY KEY
name       VARCHAR(255) NOT NULL
owner_id   BIGINT NOT NULL REFERENCES users(id)
created_at TIMESTAMP
```

The `owner` field is a `@ManyToOne` to `User`. When the organization is created, the creator automatically becomes the owner (and gets the ADMIN role in `org_members`).

### OrgMember.java → `org_members` table

```
id      BIGSERIAL PRIMARY KEY
role    VARCHAR(255) NOT NULL  -- 'ADMIN', 'MEMBER', or 'VIEWER'
user_id BIGINT NOT NULL REFERENCES users(id)
org_id  BIGINT NOT NULL REFERENCES organizations(id)
UNIQUE (user_id, org_id)
```

This is a **junction table** — it represents the many-to-many relationship between users and organizations. A user can be in many organizations, an organization can have many users. The `role` column is extra data on the relationship itself.

**Interview answer:** "OrgMember is a join table with extra data (role). In pure many-to-many you'd use @ManyToMany with @JoinTable. But because we need to store additional data (the role) on the relationship itself, we model it as a separate entity with two @ManyToOne relationships."

### Project.java → `projects` table

```
id          BIGSERIAL PRIMARY KEY
name        VARCHAR(255) NOT NULL
description TEXT
org_id      BIGINT NOT NULL REFERENCES organizations(id)
created_by  BIGINT NOT NULL REFERENCES users(id)
created_at  TIMESTAMP
```

A project belongs to one organization and was created by one user.

### Task.java → `tasks` table

```
id          BIGSERIAL PRIMARY KEY
title       VARCHAR(255) NOT NULL
description TEXT
priority    VARCHAR(255) NOT NULL  -- enum value
status      VARCHAR(255) NOT NULL  -- enum value
due_date    DATE
project_id  BIGINT NOT NULL REFERENCES projects(id)
assigned_to BIGINT REFERENCES users(id)   -- nullable! task might be unassigned
created_by  BIGINT NOT NULL REFERENCES users(id)
created_at  TIMESTAMP
updated_at  TIMESTAMP
```

Key points:
- `assigned_to` has **no `nullable = false`** — a task doesn't have to be assigned to anyone
- `@PrePersist` sets default values: `status = TODO`, `priority = MEDIUM`
- `@PreUpdate` auto-updates `updated_at` on every change — you never set this manually

**Why store enum as STRING not ORDINAL?**
`@Enumerated(EnumType.STRING)` stores `"HIGH"` in the column.
`@Enumerated(EnumType.ORDINAL)` (the default) stores `2` (the index position).

Always use STRING. With ORDINAL, if you ever reorder the enum values in code, all existing data becomes wrong. `MEDIUM` was index 1, you add a new value before it, now index 1 is something else.

### Comment.java → `comments` table

```
id         BIGSERIAL PRIMARY KEY
content    TEXT NOT NULL
task_id    BIGINT NOT NULL REFERENCES tasks(id)
created_by BIGINT NOT NULL REFERENCES users(id)
created_at TIMESTAMP
```

Simplest entity — belongs to a task and a user. Content uses `TEXT` not `VARCHAR(255)` because comments can be long.

---

## Part 6 — How Hibernate Creates Tables

With `spring.jpa.hibernate.ddl-auto=update` in `application.properties`, Hibernate:

1. At startup, connects to PostgreSQL
2. Reads all `@Entity` classes in `com.taskflow`
3. Checks what tables exist in the database
4. Creates tables that don't exist yet
5. Adds columns that are missing from existing tables
6. **Never drops tables or removes columns** (safe for development)

The generated SQL looks like:
```sql
CREATE TABLE users (
    id BIGSERIAL NOT NULL,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    created_at TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE TABLE organizations (
    id BIGSERIAL NOT NULL,
    name VARCHAR(255) NOT NULL,
    owner_id BIGINT NOT NULL,
    created_at TIMESTAMP,
    PRIMARY KEY (id),
    FOREIGN KEY (owner_id) REFERENCES users(id)
);
-- etc.
```

You can see this SQL printed in your IntelliJ console because `spring.jpa.show-sql=true` is set.

---

## Part 7 — Why Unidirectional Relationships?

You might notice: `Organization` does NOT have a `List<OrgMember> members` field. `Task` does NOT have a `List<Comment> comments` field.

These are **unidirectional** relationships — only the "child" knows about the "parent", not the other way around.

**Why not bidirectional?**

Bidirectional relationships cause two problems:
1. **StackOverflowError in toString()** — `Organization.toString()` calls `OrgMember.toString()` which calls `Organization.toString()` which calls `OrgMember.toString()`... infinitely
2. **Extra complexity** — you must carefully manage both sides of the relationship

**The solution:** When you need all tasks in a project, you ask the `TaskRepository`:
```java
taskRepository.findByProject(project);
```
Instead of:
```java
project.getTasks(); // would require bidirectional relationship
```

The repository approach is cleaner because the database query is explicit and you can add WHERE clauses, sorting, pagination — things you can't do with a simple list traversal.

---

## How to Verify Tables Were Created

After running the app with Docker PostgreSQL running, check in Terminal:

```bash
docker exec -it taskflow-postgres psql -U taskflow_user -d taskflow -c "\dt"
```

You should see:
```
           List of relations
 Schema |     Name      | Type  |    Owner
--------+---------------+-------+--------------
 public | comments      | table | taskflow_user
 public | org_members   | table | taskflow_user
 public | organizations | table | taskflow_user
 public | projects      | table | taskflow_user
 public | tasks         | table | taskflow_user
 public | users         | table | taskflow_user
```

---

## Interview Q&A — Master These

### Q: What is JPA?
JPA (Java Persistence API) is the **standard interface** for ORM in Java — defined in the `jakarta.persistence` package. It defines annotations like `@Entity`, `@Table`, `@Column`, `@ManyToOne`. Hibernate is the most popular **implementation** of this standard.

### Q: What is Hibernate?
Hibernate is an ORM (Object Relational Mapper) that implements JPA. It translates Java operations (save an object, find by id) into SQL queries. Spring Data JPA wraps Hibernate and adds repository patterns on top.

### Q: What is the difference between JPA and Hibernate?
JPA is the specification (interface). Hibernate is the implementation. You write code against JPA annotations and interfaces. At runtime, Hibernate does the actual work. This separation means you could theoretically swap Hibernate for another JPA provider (like EclipseLink) without changing your code.

### Q: What is the N+1 query problem?
When you load a list of N entities and each entity triggers 1 additional query to load a related entity. Example: loading 10 tasks with EAGER fetching fires 1 query for tasks + 10 queries for each task's project = 11 queries total. With LAZY fetching, only the initial 1 query fires.

### Q: What is `@GeneratedValue(strategy = GenerationType.IDENTITY)`?
It tells JPA to use the database's auto-increment mechanism to generate primary keys. For PostgreSQL this uses `BIGSERIAL` (or the equivalent sequence). The database generates and returns the ID on INSERT.

### Q: Why `Long` for IDs instead of `int`?
`Long` is 64-bit (up to 9.2 quintillion). `int` is 32-bit (up to ~2.1 billion). For a production system that may have millions of rows, `Long` prevents ID overflow. Always use `Long` for database primary keys.

### Q: What is `@PrePersist`?
A JPA lifecycle callback annotation. The annotated method is called automatically by JPA before inserting a new row. Used to set audit fields like `createdAt` without requiring the calling code to set them manually.

### Q: Why use `@Enumerated(EnumType.STRING)` instead of `ORDINAL`?
`STRING` stores the enum name as a string (`"HIGH"`). `ORDINAL` stores the position index (`2`). ORDINAL is dangerous because if you ever add, remove, or reorder enum values, all existing data becomes incorrect. STRING is self-documenting and safe to refactor.

### Q: What happens if you don't add `@NoArgsConstructor` to an entity?
JPA requires a no-argument constructor to create entity instances via reflection. Without it, Hibernate throws `InstantiationException` at startup. When `@Builder` is present, it generates only the all-args constructor, so `@NoArgsConstructor` must be explicitly added.

---

## Files Created in Phase 2

| File | Purpose |
|------|---------|
| `entity/Role.java` | Enum — ADMIN, MEMBER, VIEWER |
| `entity/Priority.java` | Enum — LOW, MEDIUM, HIGH, CRITICAL |
| `entity/TaskStatus.java` | Enum — TODO, IN_PROGRESS, IN_REVIEW, DONE |
| `entity/User.java` | Maps to `users` table |
| `entity/Organization.java` | Maps to `organizations` table |
| `entity/OrgMember.java` | Maps to `org_members` table (junction table with role) |
| `entity/Project.java` | Maps to `projects` table |
| `entity/Task.java` | Maps to `tasks` table (most complex entity) |
| `entity/Comment.java` | Maps to `comments` table |

---

## What's Next — Phase 3

Phase 3 is Authentication — the most interview-heavy phase. We will build:
- `UserRepository` — query users by email
- `RegisterRequest`, `LoginRequest`, `AuthResponse` DTOs
- `JwtService` — generate and validate JWT tokens
- `JwtAuthFilter` — reads JWT from every request (your `authMiddleware.ts` equivalent)
- `SecurityConfig` — replace the temporary permit-all with real JWT security
- `AuthService` — BCrypt password hashing, register, login logic
- `AuthController` — `/api/auth/register`, `/api/auth/login`, `/api/auth/me`
