
package site.easy.to.build.crm.util;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Component;
import site.easy.to.build.crm.entity.CustomerLoginInfo;
import site.easy.to.build.crm.entity.OAuthUser;
import site.easy.to.build.crm.entity.User;
import site.easy.to.build.crm.service.customer.CustomerLoginInfoService;
import site.easy.to.build.crm.service.user.OAuthUserService;
import site.easy.to.build.crm.service.user.UserService;

import java.util.List;

@Component
public class AuthenticationUtils {

    private static final String CUSTOMER_ROLE = "ROLE_CUSTOMER";

    private final UserService userService;
    private final OAuthUserService oAuthUserService;
    private final CustomerLoginInfoService customerLoginInfoService;
    private final UserDetailsService crmUserDetails;
    private final UserDetailsService customerUserDetails;

    @Autowired
    public AuthenticationUtils(
            UserService userService,
            OAuthUserService oAuthUserService,
            CustomerLoginInfoService customerLoginInfoService,
            UserDetailsService crmUserDetails,
            UserDetailsService customerUserDetails) {

        this.userService = userService;
        this.oAuthUserService = oAuthUserService;
        this.customerLoginInfoService = customerLoginInfoService;
        this.crmUserDetails = crmUserDetails;
        this.customerUserDetails = customerUserDetails;
    }

    public OAuthUser getOAuthUserFromAuthentication(Authentication authentication) {
        if (authentication == null
                || authentication.getPrincipal() == null
                || !(authentication.getPrincipal() instanceof OAuth2User oauth2User)
                || oAuthUserService == null) {
            return null;
        }

        String email = oauth2User.getAttribute("email");

        if (email == null || email.isBlank()) {
            return null;
        }

        return oAuthUserService.findBtEmail(email);
    }

    public int getLoggedInUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return -1;
        }

        if (hasRole(authentication, CUSTOMER_ROLE)) {
            CustomerLoginInfo customer = customerLoginInfoService.findByEmail(
                    authentication.getName());

            return customer == null ? -1 : customer.getId();
        }

        if (authentication.getPrincipal() instanceof OAuth2User) {
            OAuthUser oAuthUser = getOAuthUserFromAuthentication(authentication);

            if (oAuthUser == null || oAuthUser.getUser() == null) {
                return -1;
            }

            return oAuthUser.getUser().getId();
        }

        List<User> users = userService.findByUsername(authentication.getName());

        if (users == null || users.size() != 1 || users.get(0) == null) {
            return -1;
        }

        return users.get(0).getId();
    }

    public boolean checkIfAppHasAccess(String serviceAccessUrl, OAuthUser oAuthUser) {
        return oAuthUser != null
                && serviceAccessUrl != null
                && oAuthUser.getGrantedScopes() != null
                && oAuthUser.getGrantedScopes().contains(serviceAccessUrl);
    }

    public UserDetailsService getAuthenticatedUserDetailsService(
            Authentication authentication) {

        if (authentication == null
                || !(authentication.getPrincipal() instanceof
                org.springframework.security.core.userdetails.User authenticatedUser)) {
            return null;
        }

        String username = authenticatedUser.getUsername();

        if (username == null || username.isBlank()) {
            return null;
        }

        try {
            if (crmUserDetails != null
                    && username.equals(
                    crmUserDetails.loadUserByUsername(username).getUsername())) {
                return crmUserDetails;
            }
        } catch (UsernameNotFoundException ignored) {
            // Try customer authentication.
        }

        try {
            if (customerUserDetails != null
                    && username.equals(
                    customerUserDetails.loadUserByUsername(username).getUsername())) {
                return customerUserDetails;
            }
        } catch (UsernameNotFoundException ignored) {
            // No matching customer account.
        }

        return null;
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role::equals);
    }
}
