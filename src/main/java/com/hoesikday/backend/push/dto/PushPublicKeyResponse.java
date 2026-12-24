package com.hoesikday.backend.push.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "VAPID 공개키")
public record PushPublicKeyResponse(
	@Schema(description = "브라우저 구독을 만들 때 applicationServerKey에 넣는 공개키 (base64url), "
		+ "서버에 키가 없으면 null",
		example = "BEl62iUYgUivxIkv69yViEuiBIa-Ib9-SkvMeAtA3LFgDzkrxZJjSgSnfckjBJuBkr3qBUYIHBQFLXYp5Nksh8U")
	String publicKey
) {
}
