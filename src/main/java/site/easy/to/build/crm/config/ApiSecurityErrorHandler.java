package site.easy.to.build.crm.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes JSON 401/403 bodies for the stateless {@code /api/**} chain.
 *
 * <p>The browser chains redirect to HTML pages on auth failures; API clients need a status code
 * and a machine-readable body instead. The response is written directly (not via
 * {@code sendError}) so it never falls through to the HTML {@code /error} page.</p>
 */
public class ApiSecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    static final String INVALID_TOKEN_MESSAGE = "Invalid or expired bearer token";
    static final String AUTHENTICATION_REQUIRED_MESSAGE = "Authentication required";
    static final String ACCESS_DENIED_MESSAGE = "Access denied";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        write(response, request, HttpStatus.UNAUTHORIZED, AUTHENTICATION_REQUIRED_MESSAGE);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        write(response, request, HttpStatus.FORBIDDEN, ACCESS_DENIED_MESSAGE);
    }

    static void write(HttpServletResponse response, HttpServletRequest request,
                      HttpStatus status, String message) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader("WWW-Authenticate", "Bearer");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("path", request.getRequestURI());

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        OBJECT_MAPPER.writeValue(response.getOutputStream(), body);
    }
}
