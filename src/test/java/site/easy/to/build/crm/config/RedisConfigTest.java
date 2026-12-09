package site.easy.to.build.crm.config;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;
import site.easy.to.build.crm.dto.CustomerSummary;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RedisConfigTest {

    private static final CustomerSummary ACME = new CustomerSummary(
            101, "Acme Ltd", "contact@acme.example", "+91 40 1234 5678", "India",
            LocalDateTime.of(2026, 3, 14, 9, 26, 53));

    @Test
    void recentCustomersRoundTripThroughRedisSerializer() {
        Jackson2JsonRedisSerializer<List<CustomerSummary>> serializer = RedisConfig.recentCustomersSerializer();

        byte[] bytes = serializer.serialize(List.of(ACME));

        assertThat(serializer.deserialize(bytes)).containsExactly(ACME);
    }

    @Test
    void cachedJsonHasNoTypeMetadataAndUsesIsoDates() {
        String json = new String(RedisConfig.recentCustomersSerializer().serialize(List.of(ACME)),
                StandardCharsets.UTF_8);

        assertThat(json)
                .doesNotContain("@class", "site.easy.to.build.crm", "java.util")
                .contains("\"createdAt\":\"2026-03-14T09:26:53\"");
    }

    @Test
    void cachedPayloadCannotSmuggleOtherTypes() {
        byte[] polymorphicPayload = """
                [["site.easy.to.build.crm.entity.User",{"id":1,"password":"x"}]]
                """.getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> RedisConfig.recentCustomersSerializer().deserialize(polymorphicPayload))
                .isInstanceOf(SerializationException.class);
    }

    @Test
    void recentCustomersCacheUsesTypedSerializerTtlAndNoNulls() {
        RedisCacheConfiguration configuration = RedisConfig.recentCustomersConfiguration();

        assertThat(configuration.getTtl()).isEqualTo(RedisConfig.DEFAULT_TTL);
        assertThat(configuration.getAllowCacheNullValues()).isFalse();

        ByteBuffer written = configuration.getValueSerializationPair().write(List.of(ACME));
        Object read = configuration.getValueSerializationPair().read(written);
        assertThat(read).isEqualTo(List.of(ACME));
    }
}
