package site.easy.to.build.crm.api;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import site.easy.to.build.crm.config.CrmUserDetails;
import site.easy.to.build.crm.config.CustomerUserDetails;
import site.easy.to.build.crm.config.JwtService;
import site.easy.to.build.crm.config.SecurityConfig;
import site.easy.to.build.crm.config.oauth2.CustomOAuth2UserService;
import site.easy.to.build.crm.config.oauth2.OAuthLoginSuccessHandler;
import site.easy.to.build.crm.controller.ApiExceptionHandler;
import site.easy.to.build.crm.controller.CustomerApiController;
import site.easy.to.build.crm.controller.JwtAuthController;
import site.easy.to.build.crm.entity.Customer;
import site.easy.to.build.crm.entity.Role;
import site.easy.to.build.crm.entity.User;
import site.easy.to.build.crm.repository.UserRepository;
import site.easy.to.build.crm.service.customer.CustomerService;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the real {@code /api/**} security filter chain, JWT filter and REST controllers
 * end to end through MockMvc. Repositories are mocked, so no database or Redis is needed.
 */
@WebMvcTest(controllers = {JwtAuthController.class, CustomerApiController.class})
@Import({SecurityConfig.class, CrmUserDetails.class, JwtService.class, ApiExceptionHandler.class})
@TestPropertySource(properties = {
        // Test-only key (Base64 of a 48-byte string); never use outside automated tests.
        "jwt.secret=dGVzdC1vbmx5LWFwaS1zaWduaW5nLWtleS10aGF0LWlzLWxvbmctZW5vdWdoLTEyMzQ=",
        "jwt.expiration=60000"
})
class ApiSecurityTest {

    private static final String PASSWORD = "correct-horse-battery-staple";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ApplicationContext applicationContext;

    @MockBean
    private UserRepository userRepository;

    @MockBean
    private CustomerService customerService;

    // Collaborators of the browser login chains, which share SecurityConfig with the API chain.
    @MockBean
    private CustomerUserDetails customerUserDetails;

    @MockBean
    private OAuthLoginSuccessHandler oAuthLoginSuccessHandler;

    @MockBean
    private CustomOAuth2UserService customOAuth2UserService;

    private User alice;

    @BeforeEach
    void setUp() {
        alice = user(7, "alice", "active", "ROLE_EMPLOYEE");
        when(userRepository.findByUsername("alice")).thenReturn(List.of(alice));
        when(userRepository.findByUsername("bob")).thenReturn(List.of(user(8, "bob", "suspended", "ROLE_EMPLOYEE")));
        when(userRepository.findByUsername("carol")).thenReturn(List.of(user(9, "carol", "active", "ROLE_CUSTOMER")));
        when(userRepository.findByUsername("nobody")).thenReturn(List.of());
    }

    @Test
    void loginWithValidCredentialsReturnsBearerToken() throws Exception {
        mockMvc.perform(login("alice", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.expiresIn").value(60000));
    }

    @Test
    void loginWithWrongPasswordReturnsGeneric401() throws Exception {
        mockMvc.perform(login("alice", "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void loginForUnknownUserReturnsTheSameGeneric401() throws Exception {
        mockMvc.perform(login("nobody", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void loginForSuspendedUserReturnsTheSameGeneric401() throws Exception {
        mockMvc.perform(login("bob", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void loginWithBlankFieldsReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isString());
    }

    @Test
    void loginWithMalformedJsonReturns400Json() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void customersWithoutTokenReturns401JsonNotARedirect() throws Exception {
        mockMvc.perform(get("/api/customers"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void customersWithInvalidTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/customers").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or expired bearer token"));
    }

    @Test
    void customersReturnsOnlyTheCallersCustomersAsDtos() throws Exception {
        when(customerService.findByUserId(7)).thenReturn(List.of(customer(101, "Acme Ltd", alice)));

        MvcResult result = mockMvc.perform(get("/api/customers").header("Authorization", "Bearer " + tokenFor("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerId").value(101))
                .andExpect(jsonPath("$[0].name").value("Acme Ltd"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        // The DTO must not leak the owning employee or their credentials.
        assertThat(body).doesNotContain("password", "\"user\"", "alice");
    }

    @Test
    void customerRoleIsForbiddenFromTheEmployeeApiWithJson403() throws Exception {
        mockMvc.perform(get("/api/customers").header("Authorization", "Bearer " + tokenFor("carol")))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.status").value(403));

        verify(customerService, never()).findByUserId(anyInt());
    }

    @Test
    void apiRequestsDoNotCreateHttpSessions() throws Exception {
        String token = tokenFor("alice");
        when(customerService.findByUserId(7)).thenReturn(List.of());

        MvcResult result = mockMvc.perform(get("/api/customers").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void apiLoginManagerIsNotExposedAsASharedBean() {
        // A lone AuthenticationManager bean would become the parent of every filter chain,
        // letting a failed customer-portal login fall back to employee credentials.
        assertThat(applicationContext.getBeanNamesForType(AuthenticationManager.class)).isEmpty();
    }

    private String tokenFor(String username) throws Exception {
        String json = mockMvc.perform(login(username, PASSWORD))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.token");
    }

    private static RequestBuilder login(String username, String password) {
        return post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
    }

    private User user(int id, String username, String status, String roleName) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setStatus(status);
        user.setRoles(List.of(new Role(roleName)));
        return user;
    }

    private static Customer customer(int id, String name, User owner) {
        Customer customer = new Customer();
        customer.setCustomerId(id);
        customer.setName(name);
        customer.setEmail("contact@acme.example");
        customer.setCountry("India");
        customer.setUser(owner);
        customer.setCreatedAt(LocalDateTime.of(2026, 1, 1, 9, 0));
        return customer;
    }
}
