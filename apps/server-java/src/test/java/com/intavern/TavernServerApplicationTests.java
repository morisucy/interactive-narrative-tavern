package com.intavern;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
  "spring.datasource.url=jdbc:h2:mem:intavern;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
  "spring.datasource.driver-class-name=org.h2.Driver",
  "spring.datasource.username=sa",
  "spring.datasource.password=",
  "spring.data.redis.url=redis://127.0.0.1:6379",
  "intavern.minio.endpoint=http://127.0.0.1:9000",
  "intavern.minio.access-key=minioadmin",
  "intavern.minio.secret-key=minioadmin123",
  "intavern.minio.bucket=interactive-narrative-tavern"
})
class TavernServerApplicationTests {

  @Test
  void contextLoads() {
  }
}
