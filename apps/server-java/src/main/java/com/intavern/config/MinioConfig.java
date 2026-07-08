package com.intavern.config;

import io.minio.MinioClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MinioConfig {

  @Bean
  MinioClient minioClient(AppProperties properties) {
    return MinioClient.builder()
      .endpoint(properties.minio().endpoint())
      .credentials(properties.minio().accessKey(), properties.minio().secretKey())
      .build();
  }
}
