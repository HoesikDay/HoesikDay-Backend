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
 * Swagger(OpenAPI) 문서 설정
 * <ul>
 *   <li>화면: /swagger-ui.html</li>
 *   <li>OpenAPI JSON: /v3/api-docs (프론트에서 타입 생성 등에 쓸 수 있다)</li>
 * </ul>
 * 인증이 필요한 API는 화면 오른쪽 위 Authorize 버튼에 기기 토큰(POST /api/users 응답의 token)을 넣고 호출한다.
 */
@Configuration
public class OpenApiConfig {

	/** 기기 토큰 인증 방식 이름 (문서 안에서 쓰는 이름) */
	static final String DEVICE_TOKEN = "deviceToken";

	static {
		// @CurrentUser 파라미터는 요청 값이 아니라 토큰에서 채우므로 문서에 보이지 않게 한다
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
	 * {@link CurrentUser}를 쓰는 API(= 로그인한 사용자가 필요한 API)에만 자물쇠 표시와 토큰 전송을 붙인다.
	 * 모든 API에 붙이면 인증 없이 열린 역 검색 등도 토큰이 필요한 것처럼 보인다.
	 * API마다 직접 적지 않아도 되어 빠뜨릴 일이 없다.
	 * <p>
	 * {@code @CurrentUser(required = false)}(토큰이 있으면 쓰고 없어도 되는 API, 초대 미리보기 등)는 빈 요구 사항({})을 같이 넣어
	 * OpenAPI 규칙대로 "토큰 선택"으로 표시한다. Authorize를 했으면 토큰을 보내고, 안 했어도 호출할 수 있다.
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
