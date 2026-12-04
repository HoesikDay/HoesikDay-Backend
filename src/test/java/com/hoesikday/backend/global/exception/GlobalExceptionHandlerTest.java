package com.hoesikday.backend.global.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 오류 응답이 상태 코드에 맞게, ErrorResponse({code, message}) 형식으로 나오는지 확인한다.
 * 운영 코드에는 이런 오류를 일으키는 API가 아직 적어서 테스트 전용 컨트롤러로 재현한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, GlobalExceptionHandlerTest.ErrorTestController.class})
// 인증된 요청으로 보낸다: 인증이 없으면 오류 처리까지 가지 않고 401이 된다
@WithMockUser
class GlobalExceptionHandlerTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void 필수_파라미터가_없으면_400이다() throws Exception {
		mockMvc.perform(get("/test/errors/param"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"))
			.andExpect(jsonPath("$.message").value("필수 파라미터 'count'가 없습니다."));
	}

	@Test
	void 파라미터_형식이_틀리면_400이다() throws Exception {
		mockMvc.perform(get("/test/errors/param").param("count", "abc"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"))
			.andExpect(jsonPath("$.message").value("'count' 값의 형식이 올바르지 않습니다."));
	}

	@Test
	void JSON_형식이_틀리면_400이다() throws Exception {
		mockMvc.perform(post("/test/errors/body").contentType(MediaType.APPLICATION_JSON).content("{\"name\":"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"));
	}

	@Test
	void 요청_본문_검증에_실패하면_필드_메시지로_400이다() throws Exception {
		mockMvc.perform(post("/test/errors/body").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"))
			.andExpect(jsonPath("$.message").value("이름을 입력하세요."));
	}

	@Test
	void 지원하지_않는_메서드는_405다() throws Exception {
		mockMvc.perform(post("/test/errors/param"))
			.andExpect(status().isMethodNotAllowed())
			.andExpect(jsonPath("$.code").value("COMMON_405"));
	}

	@Test
	void 지원하지_않는_Content_Type은_415다() throws Exception {
		mockMvc.perform(post("/test/errors/body").contentType(MediaType.TEXT_PLAIN).content("이름"))
			.andExpect(status().isUnsupportedMediaType())
			.andExpect(jsonPath("$.code").value("COMMON_415"));
	}

	@Test
	void 없는_경로는_404다() throws Exception {
		mockMvc.perform(get("/api/no-such-path"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("COMMON_404"));
	}

	@Test
	void 처리하지_못한_예외는_500이고_내부_메시지를_내보내지_않는다() throws Exception {
		mockMvc.perform(get("/test/errors/boom"))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("COMMON_500"))
			.andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
	}

	@RestController
	static class ErrorTestController {

		@GetMapping("/test/errors/param")
		String param(@RequestParam int count) {
			return "ok";
		}

		@PostMapping("/test/errors/body")
		String body(@Valid @RequestBody NameRequest request) {
			return "ok";
		}

		@GetMapping("/test/errors/boom")
		String boom() {
			throw new IllegalStateException("내부 구현 정보가 담긴 메시지");
		}
	}

	record NameRequest(@NotBlank(message = "이름을 입력하세요.") String name) {
	}
}
