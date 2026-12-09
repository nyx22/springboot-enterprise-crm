package site.easy.to.build.crm.service.customer;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import site.easy.to.build.crm.config.RedisConfig;
import site.easy.to.build.crm.dto.CustomerSummary;
import site.easy.to.build.crm.entity.Customer;
import site.easy.to.build.crm.repository.CustomerRepository;

import java.util.List;

@Service
public class CustomerServiceImpl implements CustomerService {

    private final CustomerRepository customerRepository;

    public CustomerServiceImpl(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @Override
    public Customer findByCustomerId(int customerId) {
        return customerRepository.findByCustomerId(customerId);
    }

    @Override
    public Customer findByEmail(String email) {
        return customerRepository.findByEmail(email);
    }

    @Override
    public List<Customer> findByUserId(int userId) {
        return customerRepository.findByUserId(userId);
    }

    @Override
    public List<Customer> findAll() {
        return customerRepository.findAll();
    }

    /**
     * Saving can reassign a customer to a different employee, which changes two owners' lists,
     * so every cached "recent customers" page is evicted rather than a single key.
     */
    @Override
    @CacheEvict(value = RedisConfig.RECENT_CUSTOMERS_CACHE, allEntries = true)
    public Customer save(Customer customer) {
        return customerRepository.save(customer);
    }

    @Override
    @CacheEvict(value = RedisConfig.RECENT_CUSTOMERS_CACHE, allEntries = true)
    public void delete(Customer customer) {
        customerRepository.delete(customer);
    }

    /**
     * Returns flat {@link CustomerSummary} records instead of JPA entities, so the Redis cache
     * never stores Hibernate proxies or the owning user's sensitive fields.
     */
    @Override
    @Cacheable(value = RedisConfig.RECENT_CUSTOMERS_CACHE, key = "#userId + ':' + #limit")
    public List<CustomerSummary> getRecentCustomers(int userId, int limit) {
        Pageable pageable = PageRequest.of(0, limit);
        return customerRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable)
                .stream()
                .map(CustomerSummary::from)
                .toList();
    }

    @Override
    public long countByUserId(int userId) {
        return customerRepository.countByUserId(userId);
    }
}
