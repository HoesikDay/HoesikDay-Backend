package com.hoesikday.backend.global.config;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** allowedOrigins는 API를 호출할 수 있는 프론트 주소, .env의 FRONTEND_ORIGIN에 쉼표로 여러 개 입력 가능 */
@Validated
@ConfigurationProperties(prefix = "cors")
public record CorsProperties(@NotEmpty List<String> allowedOrigins) {
}
