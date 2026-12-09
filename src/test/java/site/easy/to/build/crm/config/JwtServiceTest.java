package site.easy.to.build.crm.config;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.SignatureException;
import io.jsonwebtoken.security.WeakKeyException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    // Test-only keys; never use these values outside automated tests.
    private static final String SECRET = Base64.getEncoder()
            .encodeToString("test-only-signing-key-that-is-at-least-32-bytes".getBytes());
    private static final String OTHER_SECRET = Base64.getEncoder()
            .encodeToString("a-different-test-key-also-at-least-32-bytes!!".getBytes());

    private static final long EXPIRATION_MS = 60_000L;
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private JwtService jwtService;
    private UserDetails user;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(SECRET, EXPIRATION_MS, Clock.fixed(NOW, ZoneOffset.UTC));
        user = userNamed("test-user");
    }

    @Test
    void generatedTokenContainsUsernameAndIsValid() {
        String token = jwtService.generateToken(user);

        assertThat(jwtService.extractUsername(token)).isEqualTo("test-user");
        assertThat(jwtService.isTokenValid(token, user)).isTrue();
        assertThat(jwtService.getExpirationMillis()).isEqualTo(EXPIRATION_MS);
    }

    @Test
    void tokenIsNotValidForADifferentUser() {
        String token = jwtService.generateToken(user);

        assertThat(jwtService.isTokenValid(token, userNamed("someone-else"))).isFalse();
    }

    @Test
    void expiredTokenIsRejected() {
        String token = jwtService.generateToken(user);
        JwtService later = new JwtService(SECRET, EXPIRATION_MS,
                Clock.fixed(NOW.plusMillis(EXPIRATION_MS + 1_000), ZoneOffset.UTC));

        assertThatThrownBy(() -> later.extractUsername(token)).isInstanceOf(ExpiredJwtException.class);
        assertThatThrownBy(() -> later.isTokenValid(token, user)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String foreignToken = new JwtService(OTHER_SECRET, EXPIRATION_MS, Clock.fixed(NOW, ZoneOffset.UTC))
                .generateToken(user);

        assertThatThrownBy(() -> jwtService.extractUsername(foreignToken))
                .isInstanceOf(SignatureException.class);
    }

    @Test
    void tamperedPayloadIsRejected() {
        String token = jwtService.generateToken(user);
        String[] parts = token.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"admin\"}".getBytes());
        String tampered = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThatThrownBy(() -> jwtService.extractUsername(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void malformedTokenIsRejected() {
        assertThatThrownBy(() -> jwtService.extractUsername("not-a-jwt"))
                .isInstanceOf(MalformedJwtException.class);
    }

    @Test
    void blankTokenOrMissingUserIsNotValid() {
        assertThat(jwtService.isTokenValid("", user)).isFalse();
        assertThat(jwtService.isTokenValid(null, user)).isFalse();
        assertThat(jwtService.isTokenValid(jwtService.generateToken(user), null)).isFalse();
    }

    @Test
    void missingSecretFailsFastAtStartup() {
        assertThatThrownBy(() -> new JwtService("", EXPIRATION_MS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void weakSecretFailsFastAtStartup() {
        String shortSecret = Base64.getEncoder().encodeToString("too-short".getBytes());

        assertThatThrownBy(() -> new JwtService(shortSecret, EXPIRATION_MS))
                .isInstanceOf(WeakKeyException.class);
    }

    @Test
    void nonPositiveExpirationFailsFastAtStartup() {
        assertThatThrownBy(() -> new JwtService(SECRET, 0))
                .isInstanceOf(IllegalStateException.class);
    }

    private static UserDetails userNamed(String username) {
        return User.withUsername(username)
                .password("not-used-by-jwt")
                .roles("EMPLOYEE")
                .build();
    }
}
