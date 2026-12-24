package com.hoesikday.backend.global.config;

import com.hoesikday.backend.global.auth.CurrentUser;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Arrays;
import java.util.Objects;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger 설정. 화면은 /swagger-ui.html, JSON은 /v3/api-docs.
 * 인증이 필요한 API는 Authorize 버튼에 기기 토큰(POST /api/users 응답의 token) 입력 후 호출
 */
@Configuration
public class OpenApiConfig {

	/** 문서 안에서 쓰는 인증 방식 이름 */
	static final String DEVICE_TOKEN = "deviceToken";

	static {
		// @CurrentUser 파라미터는 토큰에서 채우므로 문서에서 제외
		SpringDocUtils.getConfig().addAnnotationsToIgnore(CurrentUser.class);
	}

	@Bean
	public OpenAPI openApi() {
		return new OpenAPI()
			.info(new Info()
				.title("회식날 API")
				.description("직장인을 위한 회식 조율 서비스 회식날 백엔드 API")
				.version("v1"))
			.components(new Components().addSecuritySchemes(DEVICE_TOKEN, new SecurityScheme()
				.type(SecurityScheme.Type.HTTP)
				.scheme("bearer")
				.description("POST /api/users 응답의 token. Authorization: Bearer <토큰>으로 보낸다")));
	}

	/**
	 * @CurrentUser를 쓰는 API에만 자물쇠 표시와 토큰 전송 추가.
	 * required = false인 API는 빈 요구 사항({})을 함께 넣어 토큰 선택으로 표시
	 */
	@Bean
	public OperationCustomizer deviceTokenSecurityCustomizer() {
		return (operation, handlerMethod) -> {
			Arrays.stream(handlerMethod.getMethodParameters())
				.map(parameter -> parameter.getParameterAnnotation(CurrentUser.class))
				.filter(Objects::nonNull)
				.findFirst()
				.ifPresent(currentUser -> {
					operation.addSecurityItem(new SecurityRequirement().addList(DEVICE_TOKEN));
					if (!currentUser.required()) {
						operation.addSecurityItem(new SecurityRequirement());
					}
				});
			return operation;
		};
	}
}
