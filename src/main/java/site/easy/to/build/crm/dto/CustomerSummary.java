package site.easy.to.build.crm.dto;

import site.easy.to.build.crm.entity.Customer;

import java.time.LocalDateTime;

/**
 * Flat, cache-friendly view of a customer.
 *
 * <p>Cached in Redis instead of the {@link Customer} JPA entity so cache entries never contain
 * Hibernate proxies, the owning {@code User} graph, password hashes or other sensitive fields.
 * Accessor names match the properties the dashboard template reads.</p>
 */
public record CustomerSummary(
        Integer customerId,
        String name,
        String email,
        String phone,
        String country,
        LocalDateTime createdAt) {

    public static CustomerSummary from(Customer customer) {
        return new CustomerSummary(
                customer.getCustomerId(),
                customer.getName(),
                customer.getEmail(),
                customer.getPhone(),
                customer.getCountry(),
                customer.getCreatedAt());
    }
}
