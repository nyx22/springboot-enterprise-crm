package site.easy.to.build.crm.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.ExceptionMappingAuthenticationFailureHandler;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import site.easy.to.build.crm.entity.Role;
import site.easy.to.build.crm.entity.User;
import site.easy.to.build.crm.repository.UserRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CrmUserDetailsTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final CrmUserDetails crmUserDetails = new CrmUserDetails(userRepository);

    @AfterEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void activeUserIsEnabledWithRoleAuthorities() {
        when(userRepository.findByUsername("alice")).thenReturn(List.of(user("alice", "active", "ROLE_MANAGER")));

        UserDetails details = crmUserDetails.loadUserByUsername("alice");

        assertThat(details.isEnabled()).isTrue();
        assertThat(details.getUsername()).isEqualTo("alice");
        assertThat(details.getAuthorities()).extracting("authority").containsExactly("ROLE_MANAGER");
    }

    @Test
    void suspendedUserIsReturnedDisabledSoLoginCanShowTheSuspendedPage() {
        when(userRepository.findByUsername("bob")).thenReturn(List.of(user("bob", "suspended", "ROLE_EMPLOYEE")));

        UserDetails details = crmUserDetails.loadUserByUsername("bob");

        assertThat(details.isEnabled()).isFalse();
    }

    @Test
    void statelessLookupDoesNotCreateAnHttpSession() {
        when(userRepository.findByUsername("alice")).thenReturn(List.of(user("alice", "active", "ROLE_EMPLOYEE")));
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        crmUserDetails.loadUserByUsername("alice");

        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void browserLookupStoresLoggedInUserIdOnTheExistingSession() {
        when(userRepository.findByUsername("alice")).thenReturn(List.of(user("alice", "active", "ROLE_EMPLOYEE")));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(new MockHttpSession());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        crmUserDetails.loadUserByUsername("alice");

        assertThat(request.getSession(false).getAttribute("loggedInUserId")).isEqualTo(1);
    }

    @Test
    void unknownUserIsNotFound() {
        when(userRepository.findByUsername("nobody")).thenReturn(List.of());

        assertThatThrownBy(() -> crmUserDetails.loadUserByUsername("nobody"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void browserLoginSendsSuspendedUsersToTheSuspendedPage() throws Exception {
        ExceptionMappingAuthenticationFailureHandler handler = SecurityConfig.loginFailureHandler("/login");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(new MockHttpServletRequest(), response, new DisabledException("disabled"));

        assertThat(response.getRedirectedUrl()).isEqualTo(SecurityConfig.ACCOUNT_SUSPENDED_URL);
    }

    @Test
    void browserLoginSendsBadCredentialsBackToLogin() throws Exception {
        ExceptionMappingAuthenticationFailureHandler handler = SecurityConfig.loginFailureHandler("/login");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(new MockHttpServletRequest(), response, new BadCredentialsException("bad"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login");
    }

    private static User user(String username, String status, String roleName) {
        User user = new User();
        user.setId(1);
        user.setUsername(username);
        user.setPassword("{noop}secret");
        user.setStatus(status);
        user.setRoles(List.of(new Role(roleName)));
        return user;
    }
}
