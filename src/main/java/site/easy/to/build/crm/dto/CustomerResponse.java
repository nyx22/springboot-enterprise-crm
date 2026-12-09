package site.easy.to.build.crm.dto;

import site.easy.to.build.crm.entity.Customer;

import java.time.LocalDateTime;

public record CustomerResponse(
        Integer customerId,
        String name,
        String email,
        String position,
        String phone,
        String city,
        String state,
        String country,
        LocalDateTime createdAt) {

    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(
                customer.getCustomerId(), customer.getName(), customer.getEmail(),
                customer.getPosition(), customer.getPhone(), customer.getCity(),
                customer.getState(), customer.getCountry(), customer.getCreatedAt());
    }
}
