package site.easy.to.build.crm.benchmark;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import site.easy.to.build.crm.config.RedisConfig;
import site.easy.to.build.crm.dto.CustomerSummary;
import site.easy.to.build.crm.repository.CustomerRepository;
import site.easy.to.build.crm.service.customer.CustomerService;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Measures how long the dashboard's "recent customers" lookup takes with and without the Redis cache.
 *
 * <p>Runs against the same MySQL 8 and Redis 7 service containers as the rest of the CI build. It seeds
 * {@value #EMPLOYEES} employees with {@value #CUSTOMERS_PER_EMPLOYEE} customers each, then times:</p>
 * <ul>
 *   <li><b>database</b>: the uncached method body (MySQL query, Hibernate mapping, DTO conversion);</li>
 *   <li><b>cache miss</b>: the cached service call with an empty cache (database plus Redis write);</li>
 *   <li><b>cache hit</b>: the cached service call served from Redis.</li>
 * </ul>
 * <p>Results are printed as {@code BENCHMARK} lines; timings are not asserted because shared CI runners vary.</p>
 */
@SpringBootTest
class RecentCustomersCacheBenchmarkTest {

    private static final int EMPLOYEES = 20;
    private static final int CUSTOMERS_PER_EMPLOYEE = 500;
    private static final int LIMIT = 10;
    private static final int WARMUP = 200;
    private static final int MEASURED = 1000;
    private static final String PREFIX = "bench-";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private CustomerService customerService;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private CacheManager cacheManager;

    @Test
    void recentCustomersLookupWithAndWithoutRedis() {
        removeSeedData();
        try {
            List<Integer> userIds = seed();
            Cache cache = cacheManager.getCache(RedisConfig.RECENT_CUSTOMERS_CACHE);
            assertThat(cache).isNotNull();

            IntFunction<Integer> user = i -> userIds.get(i % userIds.size());

            cache.clear();
            for (int userId : userIds) {
                assertThat(customerService.getRecentCustomers(userId, LIMIT)).isEqualTo(loadFromDatabase(userId));
            }

            double[] database = time(i -> loadFromDatabase(user.apply(i)), null);
            double[] miss = time(i -> customerService.getRecentCustomers(user.apply(i), LIMIT), cache);

            userIds.forEach(id -> customerService.getRecentCustomers(id, LIMIT));
            double[] hit = time(i -> customerService.getRecentCustomers(user.apply(i), LIMIT), null);

            System.out.printf("BENCHMARK dataset: %d employees x %d customers = %d rows, limit %d, %d measured calls each%n",
                    EMPLOYEES, CUSTOMERS_PER_EMPLOYEE, EMPLOYEES * CUSTOMERS_PER_EMPLOYEE, LIMIT, MEASURED);
            report("database (no cache)", database);
            report("cache miss (db + redis write)", miss);
            report("cache hit (redis)", hit);
            System.out.printf("BENCHMARK median speedup, hit vs database: %.1fx (%.0f%% faster)%n",
                    percentile(database, 50) / percentile(hit, 50),
                    100 * (1 - percentile(hit, 50) / percentile(database, 50)));
        } finally {
            removeSeedData();
        }
    }

    /** The body of {@code CustomerServiceImpl#getRecentCustomers} without the {@code @Cacheable} proxy. */
    private List<CustomerSummary> loadFromDatabase(int userId) {
        return customerRepository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, LIMIT))
                .stream()
                .map(CustomerSummary::from)
                .toList();
    }

    private double[] time(IntFunction<Object> call, Cache clearBeforeEachCall) {
        for (int i = 0; i < WARMUP; i++) {
            if (clearBeforeEachCall != null) {
                clearBeforeEachCall.clear();
            }
            call.apply(i);
        }
        double[] millis = new double[MEASURED];
        for (int i = 0; i < MEASURED; i++) {
            if (clearBeforeEachCall != null) {
                clearBeforeEachCall.clear();
            }
            long start = System.nanoTime();
            call.apply(i);
            millis[i] = (System.nanoTime() - start) / 1_000_000.0;
        }
        Arrays.sort(millis);
        return millis;
    }

    private static double percentile(double[] sorted, int p) {
        int index = (int) Math.ceil(p / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, index))];
    }

    private static void report(String label, double[] sorted) {
        System.out.printf("BENCHMARK %-30s median %.3f ms | p95 %.3f ms | mean %.3f ms%n",
                label, percentile(sorted, 50), percentile(sorted, 95), Arrays.stream(sorted).average().orElse(0));
    }

    private List<Integer> seed() {
        for (int e = 0; e < EMPLOYEES; e++) {
            jdbc.update("INSERT INTO users (email, username, status, is_password_set) VALUES (?, ?, 'active', 1)",
                    PREFIX + e + "@example.com", PREFIX + e);
        }
        List<Integer> userIds = jdbc.queryForList(
                "SELECT id FROM users WHERE username LIKE ? ORDER BY id", Integer.class, PREFIX + "%");

        LocalDateTime now = LocalDateTime.now();
        List<Object[]> rows = new ArrayList<>();
        for (int userId : userIds) {
            for (int c = 0; c < CUSTOMERS_PER_EMPLOYEE; c++) {
                rows.add(new Object[] {
                        "Customer " + userId + "-" + c,
                        PREFIX + userId + "-" + c + "@example.com",
                        "+1-555-0100",
                        "Sample city",
                        "Sample country",
                        userId,
                        Timestamp.valueOf(now.minusMinutes(c)),
                        "Seeded by the cache benchmark"
                });
            }
        }
        jdbc.batchUpdate("INSERT INTO customer (name, email, phone, city, country, user_id, created_at, description) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", rows);
        return userIds;
    }

    private void removeSeedData() {
        jdbc.update("DELETE FROM customer WHERE email LIKE ?", PREFIX + "%");
        jdbc.update("DELETE FROM users WHERE username LIKE ?", PREFIX + "%");
        Cache cache = cacheManager.getCache(RedisConfig.RECENT_CUSTOMERS_CACHE);
        if (cache != null) {
            cache.clear();
        }
    }
}
