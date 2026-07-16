package com.intavern;

import static org.assertj.core.api.Assertions.assertThat;

import io.minio.MinioClient;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

@SpringBootTest(properties = {
  "spring.datasource.url=jdbc:h2:mem:intavern;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
  "spring.datasource.driver-class-name=org.h2.Driver",
  "spring.datasource.username=sa",
  "spring.datasource.password=",
  "spring.flyway.locations=classpath:db/test-empty",
  "spring.flyway.fail-on-missing-locations=false",
  "intavern.reference-data.import-enabled=false",
  "spring.data.redis.url=redis://127.0.0.1:6379",
  "intavern.minio.endpoint=http://127.0.0.1:9000",
  "intavern.minio.access-key=minioadmin",
  "intavern.minio.secret-key=minioadmin123",
  "intavern.minio.bucket=interactive-narrative-tavern"
})
class TavernServerApplicationTests {

  @Autowired
  private DataSource dataSource;

  @Autowired
  private StringRedisTemplate redisTemplate;

  @Autowired
  private Flyway flyway;

  @Autowired
  private MinioClient minioClient;

  @Test
  void contextLoads() {
    assertThat(dataSource).isNotNull();
    assertThat(redisTemplate).isNotNull();
    assertThat(flyway).isNotNull();
    assertThat(minioClient).isNotNull();
  }
}
