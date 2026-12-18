# Authentication Integration (Spring Security + JWT)

Every page and API in the DSA Tracker requires a logged-in user. Authentication is **stateless**: no server-side session exists. Each request carries a signed JWT (JSON Web Token), and the server verifies it on every request.

---

## 1. Overview

```
 Browser / API client                         Spring Boot app
 ────────────────────                         ───────────────
 POST /api/auth/login  {username,password} ─▶ AuthController
                                              └─ AuthenticationManager checks the password against its BCrypt hash
                       ◀─ 200 {token,...}     └─ JwtService.generateToken()
                          Set-Cookie: AUTH_TOKEN=<jwt>; HttpOnly; SameSite=Strict

 GET /api/progress/dsa                     ─▶ JwtAuthenticationFilter
   Authorization: Bearer <jwt>                 ├─ reads the token from the header OR the AUTH_TOKEN cookie
   (or the AUTH_TOKEN cookie)                  ├─ JwtService verifies the signature and expiry
                                               ├─ loads the user and puts it in the SecurityContext
                       ◀─ 200 data             └─ request reaches the controller
```

If there is no valid token:

| Request | Result |
|---|---|
| `/api/**` | `401 {"error":"Unauthorized"}` |
| Page (`/`, `/dsa`, …) | `302` redirect to `/login` |

---

## 2. Components

| File | Responsibility |
|---|---|
| `security/SecurityConfig.java` | Filter chain: public vs protected URLs, stateless sessions, 401/redirect entry point, BCrypt `PasswordEncoder`, `AuthenticationManager` |
| `security/JwtService.java` | Creates and validates HMAC-SHA signed tokens. The token's subject is the username. |
| `security/JwtAuthenticationFilter.java` | Runs once per request. It reads the token from the `Authorization: Bearer` header first, then from the `AUTH_TOKEN` cookie, and authenticates the request. |
| `security/AppUserDetailsService.java` | Loads users from the `app_user` table |
| `controller/AuthController.java` | `/api/auth/*` endpoints |
| `entity/AppUser.java`, `repository/AppUserRepository.java` | User storage (`id`, `username` unique, `password` BCrypt hash, `role`) |
| `dto/AuthRequest.java`, `dto/AuthResponse.java` | Request and response bodies |
| `templates/login.html` | Sign-in / create-account page |

The `app_user` table is created automatically on startup (`spring.jpa.hibernate.ddl-auto=update`).

---

## 3. URL access rules

| Public (no token) | Protected (token required) |
|---|---|
| `/login` | `/`, `/dsa`, `/dbms`, `/azure`, `/java`, `/docker`, `/misc` |
| `POST /api/auth/login` | `/api/progress/**` |
| `POST /api/auth/register` | `/api/misc/**` |
| `POST /api/auth/logout` | `GET /api/auth/me` |
| `/img/**`, `/error` | everything else |

To make another URL public, add it to `requestMatchers(...).permitAll()` in `SecurityConfig`.

---

## 4. API reference

### Register: `POST /api/auth/register`

Creates the account and logs the user in.

```json
{ "username": "alice", "password": "secret123" }
```

| Status | Meaning |
|---|---|
| `201` | Created. The body is the same as for login, and the cookie is set. |
| `400` | Validation failed. The username must be 3–50 characters and the password 6–100. |
| `409` | `{"error":"Username already taken"}` |

### Login: `POST /api/auth/login`

```json
{ "username": "alice", "password": "secret123" }
```

`200` response:

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInMs": 86400000,
  "username": "alice"
}
```

The response also sets `Set-Cookie: AUTH_TOKEN=<jwt>; Path=/; Max-Age=86400; HttpOnly; SameSite=Strict`.

| Status | Meaning |
|---|---|
| `401` | `{"error":"Invalid username or password"}` |
| `400` | Validation failed |

### Current user: `GET /api/auth/me` (protected)

```json
{ "username": "alice", "roles": [ { "authority": "ROLE_USER" } ] }
```

### Logout: `POST /api/auth/logout`

Returns `204` and expires the `AUTH_TOKEN` cookie.

> JWTs are stateless, so a token copied before logout stays valid until it expires. See [Limitations](#8-limitations--next-steps).

---

## 5. Using it from a client

### Browser (the built-in pages)

There's nothing to do. After login the browser stores the HttpOnly cookie, and the browser sends it automatically on page loads and same-origin `fetch` calls. Each page's nav bar includes:

- a **Logout** link that calls `POST /api/auth/logout` and then goes to `/login`
- a small `fetch` wrapper that redirects to `/login` when any API call returns `401`, for example after the token expires

### Postman / curl / other services

Log in, then send the token in the `Authorization` header:

```bash
# 1. Log in and capture the token
TOKEN=$(curl -s -X POST http://localhost:8094/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","password":"secret123"}' | jq -r .token)

# 2. Call a protected API
curl http://localhost:8094/api/progress/dsa -H "Authorization: Bearer $TOKEN"
```

In Postman, open **Authorization → Type: Bearer Token** and paste the token.

### Separate frontend (React/Angular on another origin)

The `SameSite=Strict` cookie is not sent cross-site, so use the header approach: store the `token` from the login response and send `Authorization: Bearer <token>` on every call. You also need a CORS configuration in `SecurityConfig` (`http.cors(...)`) that allows the frontend's origin.

---

## 6. Configuration

In `src/main/resources/application.properties`:

| Property | Env variable | Default | Notes |
|---|---|---|---|
| `jwt.secret` | `JWT_SECRET` | dev-only key | **Base64**-encoded HMAC key of at least 32 bytes. **Always override in production.** |
| `jwt.expiration-ms` | `JWT_EXPIRATION_MS` | `86400000` (24 h) | Token and cookie lifetime |
| `jwt.cookie-secure` | `JWT_COOKIE_SECURE` | `false` | Set to `true` when served over HTTPS |

Generate a secret:

```bash
openssl rand -base64 32
```

```powershell
[Convert]::ToBase64String((1..32 | ForEach-Object { Get-Random -Max 256 }))
```

Then pass it to the app, for example in Docker or Jenkins:

```bash
docker run -e JWT_SECRET=<generated> -e JWT_COOKIE_SECURE=true ...
```

> Changing `JWT_SECRET` invalidates every issued token, which logs all users out.

---

## 7. Security notes

- **Passwords** are hashed with BCrypt and are never stored or returned in plain text.
- **Login errors** say only "Invalid username or password". They don't reveal whether the username exists.
- **XSS:** the cookie is `HttpOnly`, so page JavaScript cannot read the token.
- **CSRF:** Spring's CSRF token is disabled because auth is stateless. Protection comes from the cookie being `SameSite=Strict`, so other sites cannot make the browser send it. Header-based (Bearer) clients are not affected by CSRF.
- **Deleted users:** a token for a deleted user is treated as anonymous.

---

## 8. Limitations / next steps

| Item | Current behaviour | Possible change |
|---|---|---|
| Open registration | Anyone can create an account | Remove `/api/auth/register` from `permitAll`, or restrict it to an `ADMIN` role |
| Shared progress | All users see the same tracker progress | Add a `username`/`user_id` column to `TrackerProgress` and `MiscQuestion`, and filter by the authenticated user |
| Logout | Clears the cookie only; the token stays valid until expiry | Shorter expiry plus refresh tokens, or a token deny-list |
| Roles | Every user is `USER` | Use `role` with `.requestMatchers(...).hasRole("ADMIN")` or `@PreAuthorize` |
| Brute force | No rate limiting on login | Add a rate limiter (e.g. Bucket4j) or account lockout |

---

## 9. Tests

`src/test/java/.../controller/AuthControllerTest.java` runs the real security filter chain and `JwtService`, with the user store mocked. It covers:

- login success (token and HttpOnly cookie), wrong password (401) and invalid body (400)
- registration success (password stored hashed) and duplicate username (409)
- protected API with no token or an invalid token (401), and with a Bearer token (200)
- protected page with no token (redirect to `/login`) and with the cookie (200)
- public login page, and logout clearing the cookie

The existing `MiscQuestionControllerTest` and `TrackerProgressControllerTest` use `@AutoConfigureMockMvc(addFilters = false)` because they test controller behaviour only.

Run the tests:

```bash
mvn test
```
