package com.intavern.health;

import com.intavern.config.AppProperties;
import io.minio.BucketExistsArgs;
import io.minio.MinioClient;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class DependencyHealthService {

  private final JdbcTemplate jdbcTemplate;
  private final StringRedisTemplate stringRedisTemplate;
  private final MinioClient minioClient;
  private final AppProperties appProperties;

  public DependencyHealthService(
    JdbcTemplate jdbcTemplate,
    StringRedisTemplate stringRedisTemplate,
    MinioClient minioClient,
    AppProperties appProperties
  ) {
    this.jdbcTemplate = jdbcTemplate;
    this.stringRedisTemplate = stringRedisTemplate;
    this.minioClient = minioClient;
    this.appProperties = appProperties;
  }

  public Map<String, Object> health() {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("status", "ok");
    result.put("service", "interactive-narrative-tavern-java-api");
    result.put("database", checkDatabase());
    return result;
  }

  public Map<String, Object> ready() {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("status", "ready");
    result.put("database", checkDatabase());
    result.put("redis", checkRedis());
    result.put("minio", checkMinio());
    return result;
  }

  private String checkDatabase() {
    Integer value = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
    return Integer.valueOf(1).equals(value) ? "connected" : "unhealthy";
  }

  private String checkRedis() {
    try (RedisConnection connection = stringRedisTemplate.getConnectionFactory().getConnection()) {
      String pong = connection.ping();
      return "PONG".equalsIgnoreCase(pong) ? "connected" : "unhealthy";
    } catch (Exception exception) {
      return "unhealthy";
    }
  }

  private String checkMinio() {
    try {
      boolean exists = minioClient.bucketExists(
        BucketExistsArgs.builder().bucket(appProperties.minio().bucket()).build()
      );
      return exists ? "connected" : "bucket_missing";
    } catch (Exception exception) {
      return "unhealthy";
    }
  }
}
