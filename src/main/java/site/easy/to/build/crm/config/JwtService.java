package site.easy.to.build.crm.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.util.Date;

/**
 * Issues and validates HS256-signed JWTs for the stateless API.
 *
 * <p>The signing key is decoded once at startup and must be at least 256 bits, so a missing or
 * weak {@code JWT_SECRET} fails fast instead of on the first login. Expired, tampered, malformed
 * and wrongly-signed tokens all raise a {@link io.jsonwebtoken.JwtException}.</p>
 */
@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long jwtExpiration;
    private final Clock clock;

    @Autowired
    public JwtService(@Value("${jwt.secret}") String base64Secret,
                      @Value("${jwt.expiration}") long jwtExpiration) {
        this(base64Secret, jwtExpiration, Clock.systemUTC());
    }

    JwtService(String base64Secret, long jwtExpiration, Clock clock) {
        if (base64Secret == null || base64Secret.isBlank()) {
            throw new IllegalStateException("jwt.secret (JWT_SECRET) must be set to a Base64-encoded key");
        }
        if (jwtExpiration <= 0) {
            throw new IllegalStateException("jwt.expiration must be a positive number of milliseconds");
        }
        // Keys.hmacShaKeyFor rejects keys shorter than 256 bits (WeakKeyException).
        this.signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret.trim()));
        this.jwtExpiration = jwtExpiration;
        this.clock = clock;
    }

    public String generateToken(UserDetails userDetails) {
        long now = clock.millis();
        return Jwts.builder()
                .setSubject(userDetails.getUsername())
                .setIssuedAt(new Date(now))
                .setExpiration(new Date(now + jwtExpiration))
                .signWith(signingKey, SignatureAlgorithm.HS256)
                .compact();
    }

    /**
     * Returns the token subject after verifying the signature and expiry.
     *
     * @throws io.jsonwebtoken.JwtException if the token is expired, tampered, malformed or signed
     *                                      with a different key
     */
    public String extractUsername(String token) {
        return parseClaims(token).getSubject();
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        if (token == null || token.isBlank() || userDetails == null) {
            return false;
        }
        // parseClaims verifies the signature and rejects expired tokens.
        String username = parseClaims(token).getSubject();
        return username != null && username.equals(userDetails.getUsername());
    }

    public long getExpirationMillis() {
        return jwtExpiration;
    }

    private Claims parseClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(signingKey)
                .setClock(() -> new Date(clock.millis()))
                .build()
                .parseClaimsJws(token)
                .getBody();
    }
}
