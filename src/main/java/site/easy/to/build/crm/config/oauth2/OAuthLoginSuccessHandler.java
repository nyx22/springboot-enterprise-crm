
package site.easy.to.build.crm.config.oauth2;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import site.easy.to.build.crm.entity.OAuthUser;
import site.easy.to.build.crm.entity.Role;
import site.easy.to.build.crm.entity.User;
import site.easy.to.build.crm.entity.UserProfile;
import site.easy.to.build.crm.service.role.RoleService;
import site.easy.to.build.crm.service.user.OAuthUserService;
import site.easy.to.build.crm.service.user.UserProfileService;
import site.easy.to.build.crm.service.user.UserService;
import site.easy.to.build.crm.util.AuthenticationUtils;
import site.easy.to.build.crm.util.StringUtils;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class OAuthLoginSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final OAuthUserService oAuthUserService;
    private final UserService userService;
    private final UserProfileService userProfileService;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final AuthenticationUtils authenticationUtils;
    private final RoleService roleService;
    private final Environment environment;

    @Autowired
    public OAuthLoginSuccessHandler(
            OAuthUserService oAuthUserService,
            UserService userService,
            UserProfileService userProfileService,
            OAuth2AuthorizedClientService authorizedClientService,
            AuthenticationUtils authenticationUtils,
            RoleService roleService,
            Environment environment) {

        this.oAuthUserService = oAuthUserService;
        this.userService = userService;
        this.userProfileService = userProfileService;
        this.authorizedClientService = authorizedClientService;
        this.authenticationUtils = authenticationUtils;
        this.roleService = roleService;
        this.environment = environment;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {

        String googleClientId = environment.getProperty(
                "spring.security.oauth2.client.registration.google.client-id");
        String googleClientSecret = environment.getProperty(
                "spring.security.oauth2.client.registration.google.client-secret");

        if (StringUtils.isEmpty(googleClientId)
                || StringUtils.isEmpty(googleClientSecret)) {
            response.sendRedirect("/error-page");
            return;
        }

        OAuth2AuthenticationToken oauthToken =
                (OAuth2AuthenticationToken) authentication;

        String registrationId = oauthToken.getAuthorizedClientRegistrationId();

        if (registrationId == null) {
            throw new ServletException(
                    "Failed to find the registrationId from the authorities");
        }

        OAuth2AuthorizedClient authorizedClient =
                authorizedClientService.loadAuthorizedClient(
                        registrationId, authentication.getName());

        if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
            throw new ServletException(
                    "Failed to retrieve the authorized Google client");
        }

        OAuth2AccessToken accessToken = authorizedClient.getAccessToken();
        OAuth2RefreshToken refreshToken = authorizedClient.getRefreshToken();

        DefaultOidcUser googleUser =
                (DefaultOidcUser) authentication.getPrincipal();

        String email = googleUser.getEmail();
        String image = googleUser.getPicture();
        String firstName = googleUser.getGivenName();
        String lastName = googleUser.getFamilyName();
        String username = email.split("@")[0];

        HttpSession session = request.getSession();

        // Preserve the existing regular-account linking flow.
        boolean previouslyUsedRegularAccount =
                session.getAttribute("loggedInUserId") != null;

        if (previouslyUsedRegularAccount) {
            int existingUserId =
                    (int) session.getAttribute("loggedInUserId");

            User regularUser = userService.findById(existingUserId);

            if (regularUser != null && regularUser.getOauthUser() == null) {
                OAuthUser existingOAuthUser =
                        oAuthUserService.findBtEmail(email);

                if (existingOAuthUser == null) {
                    existingOAuthUser = new OAuthUser();
                }

                existingOAuthUser.setEmail(email);
                existingOAuthUser.getGrantedScopes()
                        .addAll(List.of("openid", "email", "profile"));

                oAuthUserService.updateOAuthUserTokens(
                        existingOAuthUser, accessToken, refreshToken);

                oAuthUserService.save(existingOAuthUser);
                response.sendRedirect("/connect-accounts");
                return;
            }
        }

        /*
         * Resolve the CRM user in this order:
         * 1. User already linked to this Google OAuth account.
         * 2. Existing CRM account with the same email.
         * 3. Create a new CRM account.
         */
        OAuthUser existingOAuthUser =
                oAuthUserService.findBtEmail(email);

        User user = null;

        if (existingOAuthUser != null) {
            user = existingOAuthUser.getUser();
        }

        if (user == null) {
            int currentUserId =
                    authenticationUtils.getLoggedInUserId(authentication);

            if (currentUserId != -1) {
                user = userService.findById(currentUserId);
            }
        }

        boolean isNewUser = false;

        if (user == null) {
            user = userService.findByEmail(email);
        }

        if (user == null) {
            isNewUser = true;

            user = new User();
            UserProfile userProfile = new UserProfile();

            userProfile.setFirstName(firstName);
            userProfile.setLastName(lastName);
            userProfile.setOathUserImageLink(image);

            user.setEmail(email);
            user.setUsername(username);
            user.setPasswordSet(true);

            long countUsers = userService.countAllUsers();

            Role role;

            if (countUsers == 0) {
                role = roleService.findByName("ROLE_MANAGER");
                user.setStatus("active");
                userProfile.setStatus("active");
            } else {
                role = roleService.findByName("ROLE_EMPLOYEE");
                user.setStatus("inactive");
                userProfile.setStatus("inactive");
            }

            user.setRoles(List.of(role));
            user.setCreatedAt(LocalDateTime.now());

            User createdUser = userService.save(user);

            userProfile.setUser(createdUser);
            userProfileService.save(userProfile);

            user = createdUser;
        }

        /*
         * Reuse the existing OAuth record where possible.
         * Never create a second OAuth record for the same email.
         */
        OAuthUser loggedOAuthUser = user.getOauthUser();

        if (loggedOAuthUser == null) {
            loggedOAuthUser = existingOAuthUser;
        }

        if (loggedOAuthUser == null) {
            loggedOAuthUser = new OAuthUser();
        }

        loggedOAuthUser.setEmail(email);
        loggedOAuthUser.getGrantedScopes()
                .addAll(List.of("openid", "email", "profile"));

        oAuthUserService.updateOAuthUserTokens(
                loggedOAuthUser, accessToken, refreshToken);

        oAuthUserService.save(loggedOAuthUser, user);

        // Add the CRM user's authorities to the Google authentication.
        List<GrantedAuthority> authorities =
                user.getRoles().stream()
                        .map(role -> new SimpleGrantedAuthority(role.getName()))
                        .collect(Collectors.toList());

        List<GrantedAuthority> updatedAuthorities =
                new ArrayList<>(authentication.getAuthorities());

        updatedAuthorities.addAll(authorities);

        OAuth2User principal =
                (OAuth2User) authentication.getPrincipal();

        Authentication updatedAuthentication =
                new OAuth2AuthenticationToken(
                        principal,
                        updatedAuthorities,
                        registrationId);

        SecurityContextHolder.getContext()
                .setAuthentication(updatedAuthentication);

        if ("inactive".equals(user.getStatus())) {
            response.sendRedirect("/account-inactive");
        } else if ("suspended".equals(user.getStatus())) {
            response.sendRedirect("/account-suspended");
        } else {
            response.sendRedirect("/employee/settings/google-services");
        }
    }
}
