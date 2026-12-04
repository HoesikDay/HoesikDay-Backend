package com.hoesikday.backend.global.config;

import com.hoesikday.backend.global.auth.CurrentUser;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger(OpenAPI) 문서 설정
 * <ul>
 *   <li>화면: /swagger-ui.html</li>
 *   <li>OpenAPI JSON: /v3/api-docs (프론트에서 타입 생성 등에 쓸 수 있다)</li>
 * </ul>
 * TODO: 기기 토큰 인증이 들어오면 Authorization 헤더 SecurityScheme을 추가해 Swagger에서 토큰을 넣고 호출할 수 있게 한다.
 */
@Configuration
public class OpenApiConfig {

	static {
		// @CurrentUser 파라미터는 요청 값이 아니라 토큰에서 채우므로 문서에 보이지 않게 한다
		SpringDocUtils.getConfig().addAnnotationsToIgnore(CurrentUser.class);
	}

	@Bean
	public OpenAPI openApi() {
		return new OpenAPI().info(new Info()
			.title("회식날 API")
			.description("직장인을 위한 회식 조율 서비스 회식날 백엔드 API")
			.version("v1"));
	}
}
