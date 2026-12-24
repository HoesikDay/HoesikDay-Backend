package com.hoesikday.backend.push.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.push.dto.PushPublicKeyResponse;
import com.hoesikday.backend.push.dto.PushSubscriptionRequest;
import com.hoesikday.backend.push.service.PushSubscriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "알림", description = "웹 푸시 알림 구독 (회식 확정·바꾸기·취소, 시작 3시간 전)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/push")
public class PushController {

	private final PushSubscriptionService pushSubscriptionService;

	@Operation(
		summary = "VAPID 공개키",
		description = """
			- `pushManager.subscribe()`의 `applicationServerKey`에 넣는 서버 공개키
			- 서버에 키가 없으면 `publicKey`는 null, 알림 켜기 버튼 숨김 필요
			""")
	@GetMapping("/public-key")
	public ApiResponse<PushPublicKeyResponse> publicKey(@CurrentUser Long userId) {
		return ApiResponse.ok(pushSubscriptionService.publicKey());
	}

	@Operation(
		summary = "알림 켜기 (구독 저장)",
		description = """
			- 브라우저의 `PushSubscription.toJSON()` 값을 그대로 전송
			- 사용자마다 하나만 저장, 다시 보내면 새 값으로 변경
			- 브라우저가 구독을 갱신했을 때(`pushsubscriptionchange`)도 다시 전송 필요

			**받는 알림**
			- 확정·확정 바꾸기·확정 취소: 방장을 제외한 참여 멤버 (불참 포함)
			- 회식 시작 3시간 전: 확정된 회식의 참석 멤버 (불참 제외)

			**알림 본문**
			- JSON `{"title","body","url","tag"}`, 누르면 `url`(예: `/meetings/12`)로 이동
			- 회식마다 `tag`가 하나라 같은 회식의 알림은 새 알림으로 교체

			**오류**
			- 400 `PUSH_400_1`: 키 형식이 잘못됨
			- 400 `PUSH_400_2`: 지원하지 않는 푸시 서버(Chrome·Firefox·Safari·Edge 외)이거나 https가 아님
			""")
	@PutMapping("/subscription")
	public ApiResponse<Void> subscribe(@CurrentUser Long userId, @Valid @RequestBody PushSubscriptionRequest request) {
		pushSubscriptionService.subscribe(userId, request);
		return ApiResponse.ok();
	}

	@Operation(
		summary = "알림 끄기 (구독 삭제)",
		description = "내 구독 삭제, 구독이 없어도 성공. 회식방별로 끄는 기능은 없음")
	@DeleteMapping("/subscription")
	public ApiResponse<Void> unsubscribe(@CurrentUser Long userId) {
		pushSubscriptionService.unsubscribe(userId);
		return ApiResponse.ok();
	}
}
