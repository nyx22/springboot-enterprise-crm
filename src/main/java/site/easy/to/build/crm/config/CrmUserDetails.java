package site.easy.to.build.crm.config;

import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import site.easy.to.build.crm.entity.User;
import site.easy.to.build.crm.repository.UserRepository;

import java.util.List;

@Service
public class CrmUserDetails implements UserDetailsService {

    static final String SUSPENDED_STATUS = "suspended";

    private final UserRepository userRepository;

    public CrmUserDetails(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Loads an employee or manager account.
     *
     * <p>Suspended accounts are returned as <em>disabled</em> rather than throwing here. Spring
     * Security's pre-authentication checks then raise {@code DisabledException}, which the browser
     * login maps to the account-suspended page and the JWT API treats as 401. Throwing from this
     * method would instead surface as a generic authentication-service error.</p>
     */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        List<User> matchingUsers = userRepository.findByUsername(username);
        if (matchingUsers.size() != 1) {
            throw new UsernameNotFoundException("User details not found");
        }

        User user = matchingUsers.get(0);
        boolean suspended = SUSPENDED_STATUS.equalsIgnoreCase(user.getStatus());

        // Keep the browser-session attribute used by account linking, without creating a session
        // when this is called from the stateless JWT API.
        if (!suspended && RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpSession existingSession = attributes.getRequest().getSession(false);
            if (existingSession != null) {
                existingSession.setAttribute("loggedInUserId", user.getId());
            }
        }

        List<GrantedAuthority> authorities = user.getRoles().stream()
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority(role.getName()))
                .toList();

        return org.springframework.security.core.userdetails.User
                .withUsername(user.getUsername())
                .password(user.getPassword() == null ? "" : user.getPassword())
                .authorities(authorities)
                .disabled(suspended)
                .build();
    }
}
