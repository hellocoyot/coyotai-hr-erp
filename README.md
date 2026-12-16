# Jolimate

HR software for client companies (SaaS).

## Run it

Needs Java 21, Node.js and Docker.

Run from the repository root unless a folder is shown. The app: http://localhost:5173

| What | Command |
|---|---|
| Start local services | `docker compose up -d --wait` |
| Run backend (port 8080) | `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local` |
| Run frontend (port 5173) | `cd frontend && npm install && npm run dev` |
| Backend tests (Docker must be running) | `cd backend && ./mvnw test` |
| Frontend tests, lint, build | `cd frontend && npm test && npm run lint && npm run build` |
| Regenerate API types (backend running, `local` profile) | `cd frontend && npm run api:generate` |
| Browser test (app running; resets the sample admin's password) | `cd frontend && npm run e2e` |
| Test emails | http://localhost:8025 |
| First sign-in (local) | open the app, "Forgot password", `admin@example.test`, then use the link in the test mailbox |
| API documentation (`local` profile) | http://localhost:8080/swagger-ui.html |
| Stop services (data is kept) | `docker compose down` |

Local database: port 5433 (a PostgreSQL on this Mac already uses 5432).

Plan: `PLAN.md` · Progress: `STATUS.md` · Rules: `CLAUDE.md`

## Coding standards

Formatting is set in `.editorconfig`; architecture rules are in `CLAUDE.md`.
