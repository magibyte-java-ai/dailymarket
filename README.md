# DailyMarket DM 2.0

Online fresh-market grocery for Malaysia: storefront, admin back office and backend.

| Folder | What it is |
|---|---|
| `dm-app-web/` | Web app, storefront and admin (React, TypeScript, Tailwind). See `FRONTEND.md`. |
| `dm-app-services/` | Backend: API gateway and 15 Java 21 / Spring Boot services. See `README.md` and `CONVENTIONS.md`. |
| `database/` | PostgreSQL schema, migrations and sample data. The backend build copies the migrations from here. |

## Run it locally

You need Docker Desktop, Node.js 22 and, to build the backend outside Docker, JDK 21 with Maven.

1. Copy `dm-app-services/.env.example` to `dm-app-services/.env` and fill in the passwords.
2. Start the backend: `docker compose -f dm-app-services/docker-compose.yml up -d`
3. Install the web app: `npm --prefix dm-app-web install`
4. Start the web app on real data: `npm --prefix dm-app-web run dev:live`, then open http://localhost:5173

If the gateway runs on another port, set `VITE_GATEWAY_URL` in `dm-app-web/.env.live.local`.
To try the web app without a backend, use `npm --prefix dm-app-web run dev` (demo data in the browser).

## Test

- Backend: `mvn clean install` in `dm-app-services`
- Web app: `npm --prefix dm-app-web test`

Never commit `dm-app-services/.env` or anything with real passwords or keys.