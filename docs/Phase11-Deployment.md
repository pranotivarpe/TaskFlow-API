# Phase 11 — Docker & Deployment (Render)
## Complete Interview-Ready Documentation

---

## What Was Built / Changed

| File | Change |
|------|--------|
| `Dockerfile` | New — multi-stage build: Maven compiles, JRE runs |
| `.dockerignore` | New — excludes target/, .git/, docs/ from Docker context |
| `docker-compose.yml` | Updated — added `app` service alongside existing `postgres` service |
| `src/main/resources/application.properties` | Updated — all secrets now read from environment variables |

---

## Part 1 — The Dockerfile Explained

```dockerfile
# Stage 1: Build
FROM maven:3.9.6-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -q
COPY src ./src
RUN mvn package -DskipTests -q

# Stage 2: Run
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

### Why two stages (multi-stage build)?

Stage 1 uses the full Maven + JDK image (~700MB) to compile the code into a JAR.
Stage 2 uses only the JRE image (~200MB) to run it. The compiler, Maven, and source code are **not copied** into the final image.

Result: the production image is ~200MB instead of ~700MB. Smaller image = faster deploys, less cost, smaller attack surface.

```
maven:3.9.6-eclipse-temurin-21  →  compiles  →  app.jar
eclipse-temurin:21-jre          →  runs      →  app.jar  ← only this goes to production
```

**Node.js analogy:** Like `npm ci --production` — you install devDependencies to build, then only ship the production bundle.

### Why `COPY pom.xml .` before `COPY src ./src`?

Docker builds images layer by layer. Each instruction creates a layer. Layers are cached — if nothing changed, Docker reuses the cached layer.

```
Layer 1: FROM maven:3.9.6-eclipse-temurin-21    ← cached (never changes)
Layer 2: COPY pom.xml .                         ← cached unless pom.xml changed
Layer 3: RUN mvn dependency:go-offline          ← cached unless pom.xml changed
Layer 4: COPY src ./src                         ← invalidated on any code change
Layer 5: RUN mvn package                        ← re-runs only when src changes
```

If you change a Java file, only layers 4 and 5 re-run. Maven dependencies (layer 3) are already cached — no re-download. Without this pattern, every code change would re-download all dependencies.

### `ENTRYPOINT` vs `CMD`

```dockerfile
ENTRYPOINT ["java", "-jar", "app.jar"]  ← cannot be overridden at runtime
CMD ["java", "-jar", "app.jar"]         ← can be overridden: docker run image java -version
```

`ENTRYPOINT` makes the container behave like an executable — you can only pass additional JVM flags, not replace the whole command. Right for production services.

**Interview answer:** "Multi-stage Docker builds separate build-time tools from runtime tools. The compiler and source code never end up in the production image. This follows the principle of least privilege — the running container contains only what it needs to execute, nothing it could be exploited through."

---

## Part 2 — Environment Variables: The Right Way to Handle Secrets

`application.properties` now uses `${VAR_NAME:default}` for every secret:

```properties
spring.datasource.url=${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/taskflow}
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD:taskflow_pass}
jwt.secret=${JWT_SECRET:5367566B59703373367639792F423F4528482B4D6251655468576D5A71347437}
```

**How the `${VAR:default}` syntax works:**
- If `SPRING_DATASOURCE_URL` is set in the environment → use it
- If not → use `jdbc:postgresql://localhost:5432/taskflow`

This means:
- **Local development**: app works with no env vars — uses the localhost defaults
- **Production (Render)**: set the real values via Render's environment variable dashboard — they override the defaults

**Why the default JWT secret in the file is okay for development:**
The hardcoded secret is only used when `JWT_SECRET` env var is not set. In production, `JWT_SECRET` is always set on Render. Tokens signed with the dev secret are invalid in production (different key) — so leaked dev tokens can't be replayed against the live server.

**What NEVER to commit to git:**
- Real database passwords
- Real JWT secrets
- API keys

The `.gitignore` should exclude `.env` files. The defaults in `application.properties` are safe because they only apply locally.

**Interview answer:** "We use Spring's `${VAR:default}` property syntax. In production, secrets come from environment variables set in the hosting platform's dashboard — never from code. Locally, hardcoded defaults make development easy without requiring every developer to set up env vars. The two environments share the same code, different configuration."

---

## Part 3 — docker-compose.yml: Two Services

```yaml
services:
  postgres:
    image: postgres:15-alpine
    ...
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U taskflow_user -d taskflow"]
      interval: 10s

  app:
    build: .
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/taskflow
      ...
    depends_on:
      postgres:
        condition: service_healthy
```

**Key concepts:**

`SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/taskflow`
The hostname `postgres` here is the **service name**, not a domain. Docker Compose creates an internal network and registers each service by its name as a DNS hostname. The app container resolves `postgres` to the IP of the postgres container automatically.

`depends_on: condition: service_healthy`
The `app` container won't start until the `postgres` healthcheck passes. Without this, the app starts before the database is ready and crashes with "Connection refused." The healthcheck runs `pg_isready` every 10 seconds — once it passes, the app is allowed to start.

**Local Docker test commands:**
```bash
# Build and start both services
docker-compose up --build

# Start in background
docker-compose up --build -d

# View logs
docker-compose logs -f app

# Stop everything
docker-compose down

# Stop and delete the database volume (full reset)
docker-compose down -v
```

---

## Part 4 — Deploy to Render (Step by Step)

### Prerequisites
- Your project pushed to a **public GitHub repository**
- Free account at [render.com](https://render.com)

---

### Step 1 — Push to GitHub

```bash
cd "/Users/pradhanvarpe/Desktop/Project -new"

git init
git add .
git commit -m "TaskFlow API — production-ready Spring Boot backend"

# Create a new repo on github.com, then:
git remote add origin https://github.com/YOUR_USERNAME/taskflow-api.git
git branch -M main
git push -u origin main
```

---

### Step 2 — Create a PostgreSQL database on Render

1. Go to [render.com](https://render.com) → Dashboard → **New +** → **PostgreSQL**
2. Fill in:
   - **Name**: `taskflow-db`
   - **Database**: `taskflow`
   - **User**: `taskflow_user`
   - **Region**: pick the one closest to you
   - **Plan**: Free
3. Click **Create Database**
4. Wait ~1 minute for it to provision
5. On the database page, find **Connections** section. Copy these values — you'll need them in Step 4:
   - **Internal Database URL** (looks like `postgresql://taskflow_user:xxxxx@dpg-xxxxx:5432/taskflow`)
   - **Password**

---

### Step 3 — Create the Web Service

1. Dashboard → **New +** → **Web Service**
2. Connect your GitHub account if not already connected
3. Select your `taskflow-api` repository
4. Fill in:
   - **Name**: `taskflow-api`
   - **Region**: same as your database
   - **Branch**: `main`
   - **Runtime**: **Docker** ← important, select Docker not Java
   - **Plan**: Free
5. Do **not** click Deploy yet — set environment variables first

---

### Step 4 — Set Environment Variables

Still on the web service creation page, scroll down to **Environment Variables**. Add these:

| Key | Value |
|-----|-------|
| `SPRING_DATASOURCE_URL` | `jdbc:` + the Internal Database URL from Step 2. Example: `jdbc:postgresql://taskflow_user:xxxxx@dpg-xxxxx:5432/taskflow` |
| `SPRING_DATASOURCE_USERNAME` | `taskflow_user` |
| `SPRING_DATASOURCE_PASSWORD` | the password from Step 2 |
| `JWT_SECRET` | run `openssl rand -hex 32` in your terminal and paste the output |

**Generate JWT_SECRET in terminal:**
```bash
openssl rand -hex 32
```
Example output: `a3f8c2d91e6b4f7a0d5c8e2f91b3a6d4e7f0c3b9a2d5e8f1c4b7a0d3e6f9c2b5`

> Do not use your local dev secret. Generate a new one. Keep it private.

---

### Step 5 — Deploy

Click **Create Web Service**. Render will:
1. Clone your GitHub repo
2. Build the Docker image (takes 3–5 minutes on first deploy)
3. Start the container
4. Assign a public URL: `https://taskflow-api.onrender.com`

Watch the **Logs** tab — you'll see Spring Boot startup messages. When you see:
```
Started TaskflowApiApplication in X.XXX seconds
```
The app is live.

---

### Step 6 — Access the Live API

```
https://taskflow-api.onrender.com/swagger-ui.html
```

This is your **recruiter-ready URL**. Put it on your resume and GitHub README.

> **Note on cold starts:** Render's free tier spins the service down after 15 minutes of inactivity. The first request after idle takes ~30 seconds to wake up. Just warn the viewer: "First load takes ~30 seconds on the free tier."

---

### Step 7 — Test the Live Deployment

```bash
# Register
curl -s -X POST https://taskflow-api.onrender.com/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"name":"Alice","email":"alice@test.com","password":"alice123"}' | python3 -m json.tool

# Login and get token
TOKEN=$(curl -s -X POST https://taskflow-api.onrender.com/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@test.com","password":"alice123"}' | python3 -c "import sys,json; print(json.load(sys.stdin)['token'])")

# Create an org
curl -s -X POST https://taskflow-api.onrender.com/api/organizations \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"name":"My Company"}' | python3 -m json.tool
```

---

## Part 5 — Re-deploys (After Code Changes)

Render auto-deploys on every push to the `main` branch:

```bash
# Make your code change, then:
git add .
git commit -m "your change description"
git push origin main
# Render detects the push and redeploys automatically
```

You can also trigger a manual redeploy from the Render dashboard → **Manual Deploy** → **Deploy latest commit**.

---

## Interview Q&A

### Q: What is a multi-stage Docker build and why use it?

A multi-stage build uses multiple `FROM` instructions in one Dockerfile. The first stage has build tools (Maven, JDK) and compiles the code. The second stage starts fresh with only the runtime (JRE) and copies only the built artifact from stage 1. Build tools and source code never end up in the production image. The result is a smaller, more secure image — the compiler can't be exploited if it's not there.

### Q: How do you avoid committing secrets to git?

Three practices: (1) Use `${ENV_VAR:default}` in `application.properties` so production secrets come from environment variables, not code. (2) Add `.env` to `.gitignore` so local secret files are never staged. (3) For CI/CD, secrets are injected as environment variables by the platform (Render, GitHub Actions, etc.) — they never touch the codebase. If a secret is ever committed, rotate it immediately — git history is permanent.

### Q: What is `depends_on: condition: service_healthy` in Docker Compose?

It tells Docker Compose to wait until the `postgres` container's healthcheck reports healthy before starting the `app` container. Without it, both start simultaneously — the app connects to the database before it's ready and crashes. The healthcheck runs `pg_isready` (a PostgreSQL utility) every 10 seconds. After 5 consecutive successes, the container is marked healthy and the app is allowed to start.

### Q: Why is the production image based on `eclipse-temurin:21-jre` instead of `eclipse-temurin:21-jdk`?

JDK = JRE + compiler + development tools. Once the JAR is compiled in stage 1, you only need the JRE to run it. The JDK image is ~700MB; the JRE image is ~200MB. Smaller image = faster cold starts, less bandwidth, and a smaller attack surface. The principle of least privilege applies to Docker images too — don't ship tools you don't need.

### Q: What happens when you push to main on GitHub?

Render's GitHub integration uses webhooks — GitHub sends an HTTP POST to Render's servers every time code is pushed to the connected branch. Render receives the webhook, clones the latest commit, builds the Docker image, runs it in a new container, and routes traffic to it once it's healthy. The old container is kept running until the new one passes its health check, enabling zero-downtime deploys.

### Q: How does Docker networking work between the app and database containers?

Docker Compose creates a shared bridge network for all services in the same `docker-compose.yml`. Each service is registered by its service name as a DNS hostname within that network. When the app connects to `jdbc:postgresql://postgres:5432/taskflow`, Docker's internal DNS resolves `postgres` to the IP address of the postgres container. This only works within Docker networking — `postgres` as a hostname is not reachable from outside Docker.

---

## Full Project Summary — All 11 Phases Complete

| Phase | What was built |
|-------|---------------|
| 1 | Spring Boot scaffold, Maven setup, Java 21, Lombok |
| 2 | JPA entities — User, Organization, Project, Task, Comment, OrgMember |
| 3 | JWT auth — register, login, JwtService, JwtAuthFilter, SecurityConfig |
| 4 | Organizations — CRUD + RBAC + member invite/remove |
| 5 | Projects — nested resources, three-tier RBAC |
| 6 | Tasks — full lifecycle, optional filtering, assignee validation |
| 7 | Comments — thread on tasks, owner-or-admin delete |
| 8 | Exception handling — unified JSON, ForbiddenException (403), validation |
| 9 | Swagger/OpenAPI — interactive docs, JWT auth in browser |
| 10 | Unit tests — 21 tests, JUnit 5 + Mockito, 0 failures |
| 11 | Docker + Render — multi-stage build, env vars, live public URL |

**Live demo:** `https://taskflow-api.onrender.com/swagger-ui.html`
