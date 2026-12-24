package com.hoesikday.backend.global.exception;

import java.util.Arrays;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 모든 오류 응답을 ErrorResponse(code, message) 형식으로 통일.
 * ResponseEntityExceptionHandler를 상속하지 않으면 파라미터 누락·405·404 같은 요청 오류가 500으로 처리됨
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	static final String INVALID_ENCODING_MESSAGE = "요청 값의 인코딩이 잘못됐습니다. UTF-8로 보내세요.";

	@ExceptionHandler(BusinessException.class)
	public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException e) {
		ErrorCode errorCode = e.getErrorCode();
		return ResponseEntity.status(errorCode.getStatus()).body(ErrorResponse.of(errorCode));
	}

	/**
	 * 쿼리 파라미터의 UTF-8 디코딩 실패 (예: CP949로 인코딩한 한글).
	 * Tomcat이 파라미터를 읽을 때 던지는 예외로, 처리하지 않으면 500. 클라이언트 오류라 ERROR 로그 제외
	 */
	@ExceptionHandler(InvalidParameterException.class)
	public ResponseEntity<ErrorResponse> handleInvalidParameterEncoding(InvalidParameterException e) {
		log.debug("쿼리 파라미터 디코딩 실패: {}", e.getMessage());
		return ResponseEntity.status(CommonErrorCode.INVALID_INPUT.getStatus())
			.body(ErrorResponse.of(CommonErrorCode.INVALID_INPUT, INVALID_ENCODING_MESSAGE));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleException(Exception e) {
		log.error("Unhandled exception", e);
		return ResponseEntity.status(CommonErrorCode.INTERNAL_SERVER_ERROR.getStatus())
			.body(ErrorResponse.of(CommonErrorCode.INTERNAL_SERVER_ERROR));
	}

	/** Spring MVC 오류가 마지막에 거치는 곳, 기본 본문(ProblemDetail) 대신 ErrorResponse로 응답 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
		HttpStatusCode statusCode, WebRequest request) {
		// 응답이 이미 나가기 시작했으면(예: SSE) 상태 코드와 본문을 바꿀 수 없어 무시
		if (request instanceof ServletWebRequest servletRequest && servletRequest.getResponse() != null
			&& servletRequest.getResponse().isCommitted()) {
			log.warn("응답이 이미 나가 오류 응답을 쓰지 않습니다: {}", ex.toString());
			return null;
		}
		if (statusCode.is5xxServerError()) {
			log.error("Spring MVC 처리 중 서버 오류", ex);
		}
		ErrorCode errorCode = errorCodeOf(statusCode);
		String message = detailMessage(ex).orElse(errorCode.getMessage());
		return ResponseEntity.status(statusCode).headers(headers).body(ErrorResponse.of(errorCode, message));
	}

	/** 따로 정하지 않은 상태 코드는 400·500 계열로 분류 */
	private static ErrorCode errorCodeOf(HttpStatusCode statusCode) {
		return Arrays.stream(CommonErrorCode.values())
			.filter(code -> code.getStatus().value() == statusCode.value())
			.findFirst()
			.orElse(statusCode.is4xxClientError() ? CommonErrorCode.INVALID_INPUT : CommonErrorCode.INTERNAL_SERVER_ERROR);
	}

	/** 내부 구현이 드러나지 않도록 원문 예외 메시지 대신 잘못된 항목만 안내 */
	private static Optional<String> detailMessage(Exception ex) {
		return Optional.ofNullable(switch (ex) {
			case MethodArgumentNotValidException e -> {
				FieldError fieldError = e.getBindingResult().getFieldError();
				yield fieldError != null ? fieldError.getDefaultMessage() : null;
			}
			case HandlerMethodValidationException e -> e.getAllErrors().stream()
				.map(MessageSourceResolvable::getDefaultMessage)
				.findFirst()
				.orElse(null);
			case MissingServletRequestParameterException e -> "필수 파라미터 '%s'가 없습니다.".formatted(e.getParameterName());
			case TypeMismatchException e -> "'%s' 값의 형식이 올바르지 않습니다.".formatted(e.getPropertyName());
			case HttpMessageNotReadableException e -> "요청 본문을 읽을 수 없습니다. JSON 형식과 값의 종류를 확인하세요.";
			default -> null;
		});
	}
}
