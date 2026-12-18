package com.boxaro.config;

import com.boxaro.catalog.CatalogDtos;
import com.boxaro.reporting.ReportingDtos;
import com.boxaro.tenant.TenantDtos;
import com.boxaro.warehouse.WarehouseDtos;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;
import java.util.List;

@Configuration
@EnableCaching(order = Ordered.LOWEST_PRECEDENCE - 20)
public class RedisConfig {

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory cf) {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        RedisCacheConfiguration base = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(10))
                .disableCachingNullValues()
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new GenericJackson2JsonRedisSerializer(mapper)));

        return RedisCacheManager.builder(cf)
                .cacheDefaults(base)
                .withCacheConfiguration("categories", listCache(base, mapper, CatalogDtos.CategoryDto.class))
                .withCacheConfiguration("taxRates", listCache(base, mapper, CatalogDtos.TaxRateDto.class))
                .withCacheConfiguration("warehouses", listCache(base, mapper, WarehouseDtos.WarehouseDto.class))
                .withCacheConfiguration("tenantSettings", itemCache(base, mapper, TenantDtos.TenantSettingsDto.class))
                .withCacheConfiguration("dashboardAggregates", itemCache(base, mapper, ReportingDtos.DashboardDto.class).entryTtl(Duration.ofMinutes(2)))
                .build();
    }

    private <T> RedisCacheConfiguration listCache(RedisCacheConfiguration base, ObjectMapper mapper, Class<T> elemType) {
        JavaType listType = mapper.getTypeFactory().constructCollectionType(List.class, elemType);
        Jackson2JsonRedisSerializer<List<T>> serializer = new Jackson2JsonRedisSerializer<>(mapper, listType);
        return base.serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(serializer));
    }

    private <T> RedisCacheConfiguration itemCache(RedisCacheConfiguration base, ObjectMapper mapper, Class<T> itemType) {
        Jackson2JsonRedisSerializer<T> serializer = new Jackson2JsonRedisSerializer<>(mapper, itemType);
        return base.serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(serializer));
    }
}
