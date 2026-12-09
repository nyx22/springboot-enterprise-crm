package site.easy.to.build.crm.config;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import site.easy.to.build.crm.dto.CustomerSummary;

import java.time.Duration;
import java.util.List;

/**
 * Redis cache configuration.
 *
 * <p>Each cache gets a serializer bound to its concrete value type, so cached JSON carries no
 * embedded class names (no polymorphic "default typing") and can only be read back as the
 * expected type.</p>
 */
@Configuration
public class RedisConfig {

    public static final String RECENT_CUSTOMERS_CACHE = "recentCustomers";

    static final Duration DEFAULT_TTL = Duration.ofMinutes(10);

    /** SCAN batch size used when a whole cache is cleared, instead of the blocking KEYS command. */
    private static final int EVICTION_SCAN_BATCH_SIZE = 500;

    @Bean
    public RedisCacheConfiguration cacheConfiguration() {
        return baseConfiguration();
    }

    @Bean
    public RedisCacheManagerBuilderCustomizer crmCacheCustomizer(RedisConnectionFactory connectionFactory) {
        return builder -> builder
                .cacheWriter(RedisCacheWriter.nonLockingRedisCacheWriter(
                        connectionFactory, BatchStrategies.scan(EVICTION_SCAN_BATCH_SIZE)))
                .withCacheConfiguration(RECENT_CUSTOMERS_CACHE, recentCustomersConfiguration());
    }

    static RedisCacheConfiguration recentCustomersConfiguration() {
        return baseConfiguration()
                .serializeValuesWith(SerializationPair.fromSerializer(recentCustomersSerializer()));
    }

    static Jackson2JsonRedisSerializer<List<CustomerSummary>> recentCustomersSerializer() {
        ObjectMapper mapper = cacheObjectMapper();
        JavaType type = mapper.getTypeFactory().constructCollectionType(List.class, CustomerSummary.class);
        return new Jackson2JsonRedisSerializer<>(mapper, type);
    }

    private static RedisCacheConfiguration baseConfiguration() {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(DEFAULT_TTL)
                .disableCachingNullValues()
                .serializeKeysWith(SerializationPair.fromSerializer(new StringRedisSerializer()));
    }

    private static ObjectMapper cacheObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
}
