package com.hoesikday.backend.push.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "VAPID 공개키")
public record PushPublicKeyResponse(
	@Schema(description = "브라우저 구독을 만들 때 applicationServerKey로 넘기는 공개키 (base64url). "
		+ "서버에 키가 설정되지 않았으면 null (알림을 켜지 않는다)",
		example = "BEl62iUYgUivxIkv69yViEuiBIa-Ib9-SkvMeAtA3LFgDzkrxZJjSgSnfckjBJuBkr3qBUYIHBQFLXYp5Nksh8U")
	String publicKey
) {
}
