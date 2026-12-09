package site.easy.to.build.crm.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import site.easy.to.build.crm.dto.CustomerResponse;
import site.easy.to.build.crm.entity.User;
import site.easy.to.build.crm.repository.UserRepository;
import site.easy.to.build.crm.service.customer.CustomerService;

import java.util.List;

@RestController
@RequestMapping("/api/customers")
public class CustomerApiController {

    private final CustomerService customerService;
    private final UserRepository userRepository;

    public CustomerApiController(CustomerService customerService, UserRepository userRepository) {
        this.customerService = customerService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public List<CustomerResponse> getMyCustomers(Authentication authentication) {
        List<User> users = userRepository.findByUsername(authentication.getName());
        if (users.size() != 1) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated user was not found");
        }

        return customerService.findByUserId(users.get(0).getId())
                .stream()
                .map(CustomerResponse::from)
                .toList();
    }
}
