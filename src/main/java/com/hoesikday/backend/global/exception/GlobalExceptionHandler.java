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
 * 모든 오류 응답을 {@link ErrorResponse}({@code {code, message}}) 형식으로 맞춘다.
 * <p>
 * Spring MVC 요청 오류(파라미터 누락, 타입 오류, JSON 형식 오류, 405, 404 등)는 상속한
 * {@link ResponseEntityExceptionHandler}가 알맞은 상태 코드로 처리하고, 여기서는 응답 본문만 바꾼다.
 * 상속하지 않으면 이 예외들이 아래 {@code Exception} 처리로 떨어져 500이 된다.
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
	 * 쿼리 파라미터를 UTF-8로 디코딩하지 못함 (예: CP949로 인코딩한 한글 `?query=%B0%AD%B3%B2`).
	 * Tomcat은 파라미터를 처음 읽을 때(`@RequestParam` 바인딩) 디코딩하고 실패하면 이 예외를 던진다.
	 * 처리하지 않으면 아래 {@code Exception} 처리로 떨어져 500이 된다 (#32).
	 * 클라이언트가 고칠 오류라서 다른 400처럼 ERROR로 남기지 않는다.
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

	/**
	 * ResponseEntityExceptionHandler가 처리한 모든 Spring MVC 오류가 마지막에 거치는 곳.
	 * 기본 본문(ProblemDetail) 대신 ErrorResponse를 내려준다.
	 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
		HttpStatusCode statusCode, WebRequest request) {
		// 응답이 이미 나가기 시작했으면(예: SSE 스트림) 상태 코드도 본문도 바꿀 수 없다. 부모 구현처럼 무시한다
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

	/** 상태 코드에 맞는 공통 오류 코드. 따로 정하지 않은 상태 코드는 400·500 계열로 묶는다 */
	private static ErrorCode errorCodeOf(HttpStatusCode statusCode) {
		return Arrays.stream(CommonErrorCode.values())
			.filter(code -> code.getStatus().value() == statusCode.value())
			.findFirst()
			.orElse(statusCode.is4xxClientError() ? CommonErrorCode.INVALID_INPUT : CommonErrorCode.INTERNAL_SERVER_ERROR);
	}

	/** 클라이언트가 고칠 수 있게 무엇이 잘못됐는지 알려주는 메시지. 내부 구현이 드러나는 원문 예외 메시지는 쓰지 않는다 */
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
