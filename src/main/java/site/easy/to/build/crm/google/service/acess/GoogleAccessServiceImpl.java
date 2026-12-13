
package site.easy.to.build.crm.google.service.acess;

import com.google.api.client.auth.oauth2.TokenResponseException;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleRefreshTokenRequest;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.http.*;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.JsonObjectParser;
import com.google.api.client.json.gson.GsonFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.view.RedirectView;
import site.easy.to.build.crm.entity.OAuthUser;
import site.easy.to.build.crm.entity.User;
import site.easy.to.build.crm.google.config.GoogleApiProperties;
import site.easy.to.build.crm.google.config.GoogleAuthorizationCodeFlowWrapper;
import site.easy.to.build.crm.google.service.drive.GoogleDriveApiService;
import site.easy.to.build.crm.service.user.OAuthUserService;
import site.easy.to.build.crm.service.user.UserService;
import site.easy.to.build.crm.util.AuthenticationUtils;
import site.easy.to.build.crm.util.SessionUtils;
import site.easy.to.build.crm.google.util.StringSetWrapper;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.*;

@Service
public class GoogleAccessServiceImpl implements GoogleAccessService {

    @Value("${app.base-url}")
    private String domain;

    private final UserService userService;
    private final OAuthUserService oAuthUserService;
    private final GoogleApiProperties googleApiProperties;
    private final GoogleAuthorizationCodeFlowWrapper googleAuthorizationCodeFlowWrapper;
    private final GoogleDriveApiService googleDriveApiService;
    private final AuthenticationUtils authenticationUtils;

    public GoogleAccessServiceImpl(
            UserService userService,
            OAuthUserService oAuthUserService,
            GoogleApiProperties googleApiProperties,
            GoogleAuthorizationCodeFlowWrapper googleAuthorizationCodeFlowWrapper,
            GoogleDriveApiService googleDriveApiService,
            AuthenticationUtils authenticationUtils) {

        this.userService = userService;
        this.oAuthUserService = oAuthUserService;
        this.googleApiProperties = googleApiProperties;
        this.googleAuthorizationCodeFlowWrapper = googleAuthorizationCodeFlowWrapper;
        this.googleDriveApiService = googleDriveApiService;
        this.authenticationUtils = authenticationUtils;
    }

    @Override
    public RedirectView grantGoogleAccess(
            Authentication authentication,
            HttpSession session,
            boolean grantCalendarAccess,
            boolean grantGmailAccess,
            boolean grantDriveAccess,
            HttpServletRequest request) {

        String state = UUID.randomUUID().toString();
        String accessType = "offline";

        String email = ((DefaultOidcUser) authentication.getPrincipal()).getEmail();

        Set<String> newGrantedScopes = new HashSet<>();
        updateAccess(newGrantedScopes, grantCalendarAccess, SCOPE_CALENDAR);
        updateAccess(newGrantedScopes, grantGmailAccess, SCOPE_GMAIL);
        updateAccess(newGrantedScopes, grantDriveAccess, SCOPE_DRIVE);

        session.setAttribute("updatedScopes", new StringSetWrapper(newGrantedScopes));
        session.setAttribute("googleOAuthState", state);

        String[] scopes = googleApiProperties.getScope().split(",");
        Set<String> requiredScopes = new HashSet<>(Arrays.asList(scopes));
        requiredScopes.addAll(newGrantedScopes);

        String redirectUri = buildRedirectUri(request);

        List<String> requiredScopeList = new ArrayList<>(requiredScopes);
        GoogleAuthorizationCodeFlow authorizationCodeFlow =
                googleAuthorizationCodeFlowWrapper.build(requiredScopeList);

        String authorizationRequestUrl = googleApiProperties.buildAuthorizationUri(
                redirectUri,
                state,
                accessType,
                email,
                requiredScopeList,
                authorizationCodeFlow
        );

        return new RedirectView(authorizationRequestUrl);
    }

    @Override
    public String handleGrantedAccess(
            HttpSession session,
            String error,
            String authCode,
            String state,
            Authentication authentication,
            HttpServletRequest request) throws IOException {

        if ("access_denied".equals(error)) {
            return "redirect:/register";
        }

        if (authentication == null || !authentication.isAuthenticated()) {
            return "redirect:/login";
        }

        Object expectedState = session.getAttribute("googleOAuthState");
        session.removeAttribute("googleOAuthState");

        if (!(expectedState instanceof String expected)
                || state == null
                || !expected.equals(state)) {
            throw new IllegalArgumentException("Invalid Google OAuth state");
        }

        if (authCode == null || authCode.isBlank()) {
            throw new IllegalArgumentException("Missing Google authorization code");
        }

        int userId = authenticationUtils.getLoggedInUserId(authentication);

        if (userId < 0) {
            return "redirect:/login";
        }

        User user = userService.findById(userId);
        OAuthUser oAuthUser =
                authenticationUtils.getOAuthUserFromAuthentication(authentication);

        if (user == null || oAuthUser == null) {
            return "redirect:/login";
        }

        handleScopeChanges(session, oAuthUser);

        List<String> requiredScopes =
                new ArrayList<>(oAuthUser.getGrantedScopes());

        GoogleAuthorizationCodeFlow flow =
                googleAuthorizationCodeFlowWrapper.build(requiredScopes);

        String redirectUri = buildRedirectUri(request);

        GoogleTokenResponse tokenResponse = flow.newTokenRequest(authCode)
                .setRedirectUri(redirectUri)
                .execute();

        oAuthUser.setAccessToken(tokenResponse.getAccessToken());

        // Google may omit the refresh token when an existing grant is reused.
        // Preserve the previously stored refresh token in that case.
        String newRefreshToken = tokenResponse.getRefreshToken();
        if (newRefreshToken != null && !newRefreshToken.isBlank()) {
            oAuthUser.setRefreshToken(newRefreshToken);
        }

        Long expiresInSeconds = tokenResponse.getExpiresInSeconds();
        if (expiresInSeconds != null) {
            oAuthUser.setAccessTokenExpiration(
                    Instant.now().plusSeconds(expiresInSeconds)
            );
        }

        Set<String> actualGrantedScopes = extractActualGrantedScopes(tokenResponse);
        if (!actualGrantedScopes.isEmpty()) {
            oAuthUser.setGrantedScopes(actualGrantedScopes);
        }

        oAuthUserService.save(oAuthUser, user);

        if (actualGrantedScopes.contains(SCOPE_DRIVE)) {
            try {
                googleDriveApiService.findOrCreateTemplateFolder(
                        oAuthUser, "Templates");
            } catch (IOException | GeneralSecurityException ignored) {
                // Drive folder creation should not prevent the settings page from loading.
            }
        }

        return "redirect:/employee/settings/google-services";
    }

    public void verifyAccessAndHandleRevokedToken(
            OAuthUser oAuthUser,
            User user,
            List<String> scopesToCheck) throws IOException {

        if (oAuthUser == null || user == null) {
            return;
        }

        String refreshToken = oAuthUser.getRefreshToken();

        // A refresh token is not guaranteed to be returned on every Google consent.
        // Do not construct GoogleRefreshTokenRequest with a null or blank value.
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }

        try {
            HttpTransport httpTransport = new NetHttpTransport();
            GsonFactory jsonFactory = GsonFactory.getDefaultInstance();

            GoogleRefreshTokenRequest refreshTokenRequest =
                    new GoogleRefreshTokenRequest(
                            httpTransport,
                            jsonFactory,
                            refreshToken,
                            googleApiProperties.getClientId(),
                            googleApiProperties.getClientSecret()
                    );

            GoogleTokenResponse tokenResponse = refreshTokenRequest.execute();

            if (tokenResponse.getAccessToken() != null) {
                oAuthUser.setAccessToken(tokenResponse.getAccessToken());

                Long expiresInSeconds = tokenResponse.getExpiresInSeconds();
                if (expiresInSeconds != null) {
                    oAuthUser.setAccessTokenExpiration(
                            Instant.now().plusSeconds(expiresInSeconds)
                    );
                }

                oAuthUserService.save(oAuthUser, user);
            }

            HttpRequestFactory requestFactory =
                    httpTransport.createRequestFactory(
                            request -> request.setParser(
                                    new JsonObjectParser(jsonFactory))
                    );

            GenericUrl url = new GenericUrl(
                    "https://www.googleapis.com/oauth2/v3/tokeninfo"
            );
            url.set("access_token", tokenResponse.getAccessToken());

            HttpRequest request = requestFactory.buildGetRequest(url);
            request.execute().disconnect();

        } catch (TokenResponseException e) {
            if (e.getDetails() != null
                    && "invalid_grant".equals(e.getDetails().getError())) {

                // The refresh token is expired or revoked. Remove the optional
                // service grants so the user can grant access again.
                Set<String> grantedScopes =
                        oAuthUser.getGrantedScopes() == null
                                ? new HashSet<>()
                                : new HashSet<>(oAuthUser.getGrantedScopes());

                if (scopesToCheck != null) {
                    grantedScopes.removeAll(scopesToCheck);
                }

                oAuthUser.setGrantedScopes(grantedScopes);
                oAuthUser.setRefreshToken(null);
                oAuthUserService.save(oAuthUser, user);
                return;
            }

            throw e;
        }
    }

    private String buildRedirectUri(HttpServletRequest request) {
        String baseUrl = domain == null ? "" : domain.trim();

        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }

        String contextPath = request.getContextPath();
        String homePath = (contextPath == null || contextPath.isEmpty())
                ? "/"
                : contextPath + "/";

        return baseUrl + homePath + REDIRECT_URI;
    }

    private void updateAccess(
            Set<String> grantedScopes,
            boolean grantAccess,
            String scope) {

        if (grantAccess) {
            grantedScopes.add(scope);
        } else {
            grantedScopes.remove(scope);
        }
    }

    private void handleScopeChanges(HttpSession session, OAuthUser oAuthUser) {
        StringSetWrapper wrapper = SessionUtils.getSessionAttribute(
                session, "updatedScopes", StringSetWrapper.class);

        Set<String> scopesToRemove = new HashSet<>();
        Set<String> scopesToAdd = new HashSet<>();
        boolean scopeChanges = false;

        Set<String> baseScopes = new HashSet<>(
                Arrays.asList(googleApiProperties.getScope().split(","))
        );

        Set<String> currentScopes = oAuthUser.getGrantedScopes() == null
                ? new HashSet<>()
                : new HashSet<>(oAuthUser.getGrantedScopes());

        if (wrapper != null && wrapper.getStringSet() != null) {
            for (String scope : wrapper.getStringSet()) {
                if (!currentScopes.contains(scope)) {
                    scopesToAdd.add(scope);
                    scopeChanges = true;
                }
            }
        }

        for (String scope : currentScopes) {
            if (!baseScopes.contains(scope)
                    && (wrapper == null
                    || wrapper.getStringSet() == null
                    || !wrapper.getStringSet().contains(scope))) {

                scopesToRemove.add(scope);
                scopeChanges = true;
            }
        }

        currentScopes.addAll(scopesToAdd);
        currentScopes.removeAll(scopesToRemove);
        oAuthUser.setGrantedScopes(currentScopes);

        if (scopeChanges) {
            oAuthUserService.revokeAccess(oAuthUser);
        }
    }

    private Set<String> extractActualGrantedScopes(
            GoogleTokenResponse tokenResponse) {

        Object scopeValue = tokenResponse.get("scope");

        if (scopeValue == null || scopeValue.toString().isBlank()) {
            return Collections.emptySet();
        }

        Set<String> actualGrantedScopes = new HashSet<>(
                Arrays.asList(scopeValue.toString().split("\\s+"))
        );

        Set<String> userGrantedScopes = new HashSet<>();

        for (String scope : actualGrantedScopes) {
            if (scope.contains("userinfo.")) {
                if (scope.contains("email")) {
                    userGrantedScopes.add("email");
                }
                if (scope.contains("profile")) {
                    userGrantedScopes.add("profile");
                }
            } else {
                userGrantedScopes.add(scope);
            }
        }

        return userGrantedScopes;
    }
}
