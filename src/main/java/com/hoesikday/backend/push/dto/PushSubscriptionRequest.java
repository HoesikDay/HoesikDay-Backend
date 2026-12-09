package com.hoesikday.backend.push.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 브라우저 {@code PushSubscription.toJSON()} 그대로 (expirationTime 등 다른 값은 무시한다) */
@Schema(description = "웹 푸시 구독 (브라우저 PushSubscription.toJSON() 그대로)")
public record PushSubscriptionRequest(
	@Schema(description = "푸시 서버 주소", example = "https://fcm.googleapis.com/fcm/send/dQw4w9WgXcQ:APA91b...")
	@NotBlank(message = "endpoint를 입력하세요.")
	@Size(max = 2048, message = "endpoint가 너무 깁니다.")
	String endpoint,

	@Schema(description = "암호화 키")
	@NotNull(message = "keys를 입력하세요.")
	@Valid
	Keys keys
) {

	public record Keys(
		@Schema(description = "브라우저 공개키 (P-256, base64url)",
			example = "BNcRdreALRFXTkOOUHK1EtK2wtaz5Ry4YfYCA_0QTpQtUbVlUls0VJXg7A8u-Ts1XbjhazAkj7I99e8QcYP7DkM")
		@NotBlank(message = "p256dh를 입력하세요.")
		@Size(max = 100, message = "p256dh가 너무 깁니다.")
		String p256dh,

		@Schema(description = "auth 비밀 (16바이트, base64url)", example = "tBHItJI5svbpez7KI4CCXg")
		@NotBlank(message = "auth를 입력하세요.")
		@Size(max = 50, message = "auth가 너무 깁니다.")
		String auth
	) {
	}
}
