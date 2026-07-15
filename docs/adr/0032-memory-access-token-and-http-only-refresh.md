---
status: accepted
---

# Keep access tokens in memory and refresh tokens in HttpOnly cookies

Browser clients hold short-lived access tokens only in memory and restore login after reload through a rotating refresh token stored in an `HttpOnly`, `Secure`, `SameSite=Lax` cookie. Refresh tokens never appear in JSON or JavaScript storage, refresh and logout enforce origin and CSRF protections, and the legacy `localStorage` token path is removed after transition. Player and admin applications share the identity service but maintain their own in-memory access token state.
