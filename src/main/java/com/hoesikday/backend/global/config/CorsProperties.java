package com.hoesikday.backend.global.config;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * CORS 설정 ({@code cors.*}).
 *
 * @param allowedOrigins 브라우저에서 API를 호출할 수 있는 프론트 주소 (예: http://localhost:3000).
 *                       .env의 FRONTEND_ORIGIN에 쉼표로 여러 개를 적을 수 있다
 */
@Validated
@ConfigurationProperties(prefix = "cors")
public record CorsProperties(@NotEmpty List<String> allowedOrigins) {
}
