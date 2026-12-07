package com.hoesikday.backend;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Swagger 문서가 만들어지는지 확인한다.
 * springdoc은 Spring Boot·Spring MVC 버전에 민감해서, 버전을 올렸을 때 문서 생성이 깨지면 여기서 잡힌다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OpenApiDocsTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void OpenAPI_문서에_API가_들어_있다() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.info.title").value("회식날 API"))
			.andExpect(jsonPath("$.paths['/api/stations'].get.summary").value("역 이름 검색"))
			// @CurrentUser 파라미터는 토큰에서 채우므로 문서에 요청 파라미터로 나오지 않는다
			.andExpect(jsonPath("$.paths['/api/users/me'].get.summary").value("내 정보 조회"))
			.andExpect(jsonPath("$.paths['/api/users/me'].get.parameters").doesNotExist())
			// 토큰이 필요한 API에만 기기 토큰 인증이 붙는다
			.andExpect(jsonPath("$.components.securitySchemes.deviceToken.scheme").value("bearer"))
			.andExpect(jsonPath("$.paths['/api/users/me'].get.security[0].deviceToken").exists())
			.andExpect(jsonPath("$.paths['/api/users/me'].patch.security[0].deviceToken").exists())
			.andExpect(jsonPath("$.paths['/api/stations'].get.security").doesNotExist())
			.andExpect(jsonPath("$.paths['/api/users'].post.security").doesNotExist())
			// 토큰이 선택인 API(초대 미리보기)는 기기 토큰 + 빈 요구 사항({})으로 "토큰 없어도 됨"을 나타낸다
			.andExpect(jsonPath("$.paths['/api/rooms/invite/{code}'].get.security.length()").value(2))
			.andExpect(jsonPath("$.paths['/api/rooms/invite/{code}'].get.security[0].deviceToken").exists())
			.andExpect(jsonPath("$.paths['/api/rooms/invite/{code}'].get.security[1]").isEmpty())
			.andExpect(jsonPath("$.paths['/api/rooms/invite/{code}/members'].post.security.length()").value(1))
			// 수정 요청의 Optional 필드가 안쪽 타입으로 문서에 나온다
			.andExpect(jsonPath("$.components.schemas.UpdateMyInfoRequest.properties.homeStationId.type", hasItem("integer")))
			.andExpect(jsonPath("$.components.schemas.UpdateMyInfoRequest.properties.dietNote.type", hasItem("string")));
	}

	@Test
	void Swagger_화면이_열린다() throws Exception {
		mockMvc.perform(get("/swagger-ui/index.html"))
			.andExpect(status().isOk())
			.andExpect(content().string(containsString("swagger-ui")));
	}
}
