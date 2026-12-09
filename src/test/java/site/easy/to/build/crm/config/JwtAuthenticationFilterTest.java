package site.easy.to.build.crm.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthenticationFilterTest {

    private static final String SECRET = Base64.getEncoder()
            .encodeToString("test-only-signing-key-that-is-at-least-32-bytes".getBytes());
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final Map<String, UserDetails> users = new HashMap<>();
    private final UserDetailsService userDetailsService = username -> {
        UserDetails user = users.get(username);
        if (user == null) {
            throw new UsernameNotFoundException("not found");
        }
        return user;
    };

    private JwtService jwtService;
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(SECRET, 60_000L, Clock.fixed(NOW, ZoneOffset.UTC));
        filter = new JwtAuthenticationFilter(jwtService, userDetailsService);
        users.put("alice", User.withUsername("alice").password("x").roles("EMPLOYEE").build());
        users.put("suspended", User.withUsername("suspended").password("x").roles("EMPLOYEE").disabled(true).build());
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void requestWithoutAuthorizationHeaderPassesThroughUnauthenticated() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Authentication> seen = new AtomicReference<>();

        filter.doFilter(new MockHttpServletRequest("GET", "/api/customers"), response, capture(seen));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.get()).isNull();
    }

    @Test
    void validTokenAuthenticatesTheRequestWithUserRoles() throws Exception {
        String token = jwtService.generateToken(users.get("alice"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Authentication> seen = new AtomicReference<>();

        filter.doFilter(bearer(token), response, capture(seen));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.get()).isNotNull();
        assertThat(seen.get().getName()).isEqualTo("alice");
        assertThat(seen.get().getAuthorities()).extracting("authority").containsExactly("ROLE_EMPLOYEE");
    }

    @Test
    void bearerSchemeIsCaseInsensitive() throws Exception {
        String token = jwtService.generateToken(users.get("alice"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/customers");
        request.addHeader("Authorization", "bearer " + token);
        AtomicReference<Authentication> seen = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(), capture(seen));

        assertThat(seen.get()).isNotNull();
    }

    @Test
    void malformedTokenIsRejectedWithJson401() throws Exception {
        assertRejected(bearer("not-a-jwt"));
    }

    @Test
    void emptyBearerTokenIsRejectedWithJson401() throws Exception {
        assertRejected(bearer(""));
    }

    @Test
    void expiredTokenIsRejectedWithJson401() throws Exception {
        JwtService past = new JwtService(SECRET, 1_000L, Clock.fixed(NOW.minusSeconds(3_600), ZoneOffset.UTC));
        assertRejected(bearer(past.generateToken(users.get("alice"))));
    }

    @Test
    void tokenForDeletedUserIsRejectedWithJson401() throws Exception {
        String token = jwtService.generateToken(User.withUsername("ghost").password("x").roles("EMPLOYEE").build());
        assertRejected(bearer(token));
    }

    @Test
    void tokenForSuspendedUserIsRejectedWithJson401() throws Exception {
        assertRejected(bearer(jwtService.generateToken(users.get("suspended"))));
    }

    private void assertRejected(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer");
        assertThat(response.getContentAsString()).contains(ApiSecurityErrorHandler.INVALID_TOKEN_MESSAGE);
        assertThat(chain.getRequest()).as("filter chain must not continue").isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private static MockHttpServletRequest bearer(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/customers");
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    private static FilterChain capture(AtomicReference<Authentication> seen) {
        return (req, res) -> seen.set(SecurityContextHolder.getContext().getAuthentication());
    }
}
