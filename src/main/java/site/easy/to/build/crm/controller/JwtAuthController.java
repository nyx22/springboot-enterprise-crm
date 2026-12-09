package site.easy.to.build.crm.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import site.easy.to.build.crm.config.CrmUserDetails;
import site.easy.to.build.crm.config.JwtService;
import site.easy.to.build.crm.dto.JwtLoginRequest;
import site.easy.to.build.crm.dto.JwtLoginResponse;

@RestController
@RequestMapping("/api/auth")
public class JwtAuthController {

    static final String INVALID_CREDENTIALS_MESSAGE = "Invalid username or password";

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    /**
     * Builds a private authentication manager for employee and manager accounts.
     *
     * <p>Deliberately not a Spring bean: a lone {@code AuthenticationManager} bean becomes the
     * parent manager of every security filter chain, so a failed customer-portal login would
     * fall back to employee credentials.</p>
     */
    public JwtAuthController(CrmUserDetails crmUserDetails, PasswordEncoder passwordEncoder, JwtService jwtService) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(passwordEncoder);
        provider.setUserDetailsService(crmUserDetails);
        this.authenticationManager = new ProviderManager(provider);
        this.jwtService = jwtService;
    }

    /**
     * Exchanges employee credentials for a signed JWT.
     *
     * <p>Unknown users, wrong passwords and suspended accounts all return the same generic 401,
     * so the endpoint cannot be used to discover which usernames exist.</p>
     */
    @PostMapping("/login")
    public ResponseEntity<JwtLoginResponse> login(@Valid @RequestBody JwtLoginRequest request) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));
        } catch (AuthenticationException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_CREDENTIALS_MESSAGE);
        }

        UserDetails userDetails = (UserDetails) authentication.getPrincipal();
        String token = jwtService.generateToken(userDetails);
        return ResponseEntity.ok(new JwtLoginResponse(token, jwtService.getExpirationMillis()));
    }
}
