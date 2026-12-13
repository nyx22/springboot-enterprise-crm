# Design notes: JWT API, Redis caching and CI

These notes cover the changes this fork makes on top of [wp-ahmed/crm](https://github.com/wp-ahmed/crm).

## Security filter chains

| Order | Matcher | Purpose |
|-------|---------|---------|
| 0 | `/api/**` | Stateless JWT API: no session, no CSRF, no form login, JSON errors |
| 1 | `/customer-login/**` | Customer portal form login (upstream) |
| 2 | everything else | Employee/manager form login and Google OAuth2 (upstream) |

- **JSON errors on the API.** `ApiSecurityErrorHandler` is both the entry point (401) and the access-denied handler (403) for the API chain. It writes JSON directly instead of going through `sendError`, so a 401 never renders the HTML `/error` page and a 403 never follows the browser chain's redirect to `/access-denied`.
- **The JWT filter is not a Spring bean.** Spring Boot automatically registers every `Filter` bean as a servlet filter for all URLs. `JwtAuthenticationFilter` is created inside the API chain only, so it never runs on browser requests.
- **Private API authentication manager.** `JwtAuthController` builds its own `ProviderManager`/`DaoAuthenticationProvider` over `CrmUserDetails`. If it were registered as an `AuthenticationManager` bean, Spring Security would make it the parent manager of every chain, and a failed customer-portal login would fall back to employee credentials. `ApiSecurityTest` asserts that no such bean exists.

## Token handling (`JwtService`)

- The Base64 key is decoded once at startup. A missing key, a key shorter than 256 bits, or a non-positive expiry fails startup instead of failing on the first request.
- Tokens carry `sub`, `iat` and `exp`. Parsing verifies the signature and expiry, and a token is only accepted if its subject matches a currently enabled user.
- An injectable `Clock` makes expiry testable without sleeping.
- Every parse failure (malformed, tampered, wrong key, expired) returns the same 401 message, so responses do not help anyone probe tokens.

## Suspended accounts

`CrmUserDetails` returns a suspended user as a disabled `UserDetails` instead of throwing. Spring Security's account-status checks then raise `DisabledException`:

- **Browser login:** an `ExceptionMappingAuthenticationFailureHandler` maps `DisabledException` to the existing `/account-suspended` page, preserving the upstream behaviour.
- **API login:** the same generic 401 as a wrong password, so the endpoint cannot be used to tell which usernames exist or are suspended.
- **API requests:** a token issued before suspension stops working immediately, because the filter checks `isEnabled()` on every request.

The `loggedInUserId` session attribute, used by the upstream account-linking flow, is only written to a session that already exists. Stateless API calls therefore never create a session.

## Redis cache

- `getRecentCustomers` returns `List<CustomerSummary>` (a small record) instead of Hibernate entities. Caching entities serialized lazy proxies and the owning `User`, including the password hash.
- Each cache gets a serializer bound to its concrete type. There is no polymorphic default typing and no class names in the JSON, so a tampered cache entry cannot be deserialized into another type.
- The cache key is `userId:limit`, entries live for 10 minutes, and nulls are not cached.
- Saving or deleting a customer clears the `recentCustomers` cache with `allEntries = true`. Clearing uses `BatchStrategies.scan(500)`, so Redis runs incremental `SCAN` rather than a blocking `KEYS` command.

### Benchmark

`RecentCustomersCacheBenchmarkTest` runs in CI against the MySQL 8 and Redis 7 service containers. It seeds 20 employees with 500 customers each (10,000 rows) and times 1,000 `getRecentCustomers(userId, 10)` calls per mode after 200 warm-up calls. It prints the results and does not assert timings, because shared runners vary.

| Mode | Run 1 median | Run 2 median |
|------|--------------|--------------|
| Database, no cache | 2.14 ms | 1.70 ms |
| Cache miss (database plus Redis write) | 2.71 ms | 2.12 ms |
| Cache hit (Redis) | 0.32 ms | 0.15 ms |
| Hit vs database | 85% faster (6.7x) | 91% faster (11.4x) |

MySQL runs on the same host as the app in CI, so the database figure is a best case; a networked database would widen the gap. The benchmark covers this one lookup, not the whole dashboard request, which also loads tickets, leads, contracts and weather data.

## Tests

| Test | Covers |
|------|--------|
| `JwtServiceTest` | Issue/validate, wrong user, expiry via fixed clock, foreign key, tampered and malformed tokens, missing/weak key, invalid expiry |
| `JwtAuthenticationFilterTest` | Pass-through without header, valid token, case-insensitive scheme, empty/invalid/expired tokens, unknown and suspended users |
| `CrmUserDetailsTest` | Authorities mapping, suspended means disabled, unknown user, no session creation, browser failure redirects |
| `ApiSecurityTest` | The full `/api/**` chain through MockMvc: login success and generic failures, validation and malformed-JSON 400s, JSON 401/403 with no redirects, DTO contents, no HTTP session, no shared `AuthenticationManager` bean |
| `RedisConfigTest` | Typed serializer round trip, no type metadata, polymorphic payload rejected, TTL and null policy |
| `CrmApplicationTests` | The full application context against MySQL 8 and Redis 7 (CI service containers) |
| `RecentCustomersCacheBenchmarkTest` | Seeds 10,000 customers, checks cached and uncached results match, and prints median/p95 timings with and without Redis |
