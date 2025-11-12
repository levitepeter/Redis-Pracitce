package com.ecommerceapp.redis_practice.Services;

import com.ecommerceapp.redis_practice.Dtos.FakeStoreProductDto;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Set;

@Service
public class ProductService {
    static final String FAKE_STORE_API_URL = "https://fakestoreapi.com/products/";
    static final String PRODUCTS_HASH = "PRODUCTS";
    static final String PRODUCTS_LRU = "PRODUCTS_LRU";
    static final int MAX_CACHE_SIZE = 5;

    private RestTemplate restTemplate = new RestTemplate();
    private RedisTemplate<String,Object> redisTemplate;

    public ProductService(RestTemplate restTemplate, RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.restTemplate = restTemplate;
    }

    public FakeStoreProductDto getFakeStoreProduct(String id) {
        String field = "PRODUCT_" + id;

        // try cache
        FakeStoreProductDto product = (FakeStoreProductDto) redisTemplate
                .opsForHash()
                .get(PRODUCTS_HASH, field);
        if (product != null) {
            // FIFO: do not update insertion timestamp on access
            return product;
        }

        // fetch from remote
        String url = FAKE_STORE_API_URL + id;
        product = restTemplate.getForObject(url, FakeStoreProductDto.class);

        if (product == null) {
            return null;
        }

        // check cache size and evict oldest-added (FIFO) if full
        Long size = redisTemplate.opsForHash().size(PRODUCTS_HASH);
        if (size != null && size >= MAX_CACHE_SIZE) {
            Set<Object> fifoSet = redisTemplate.opsForZSet().range(PRODUCTS_LRU, 0, 0);
            if (fifoSet != null && !fifoSet.isEmpty()) {
                Object fifoMember = fifoSet.iterator().next();
                if (fifoMember != null) {
                    String fifoField = fifoMember.toString();
                    // remove from hash and FIFO set
                    redisTemplate.opsForHash().delete(PRODUCTS_HASH, fifoField);
                    redisTemplate.opsForZSet().remove(PRODUCTS_LRU, fifoField);
                }
            }
        }

        // put into cache and record insertion time
        redisTemplate.opsForHash().put(PRODUCTS_HASH, field, product);
        redisTemplate.opsForZSet().add(PRODUCTS_LRU, field, (double) System.currentTimeMillis());

        return product;
    }
}
