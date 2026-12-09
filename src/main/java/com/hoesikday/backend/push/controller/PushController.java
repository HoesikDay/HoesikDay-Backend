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
			브라우저 구독을 만들 때 쓰는 서버 공개키입니다.
			`registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: publicKey })`로 넘깁니다.

			- 서버에 키가 설정되지 않았으면 `publicKey`가 null입니다. 이때는 알림 켜기를 보여 주지 않습니다.
			""")
	@GetMapping("/public-key")
	public ApiResponse<PushPublicKeyResponse> publicKey(@CurrentUser Long userId) {
		return ApiResponse.ok(pushSubscriptionService.publicKey());
	}

	@Operation(
		summary = "알림 켜기 (구독 저장)",
		description = """
			브라우저 구독(`PushSubscription.toJSON()`)을 그대로 보냅니다. **사용자마다 하나**만 저장하고,
			다시 보내면 새 값으로 바꿉니다. 브라우저가 구독을 갱신했을 때(`pushsubscriptionchange`)도 다시 보냅니다.

			받는 알림:

			| 언제 | 받는 사람 |
			|---|---|
			| 확정 · 확정 바꾸기 · 확정 취소 | 참여 중인 멤버 (한 방장 제외, 불참 포함) |
			| 회식 시작 3시간 전 | 확정된 회식의 참석 멤버 (불참 제외) |

			알림 본문은 JSON `{"title","body","url","tag"}`입니다. 서비스 워커가 `title`·`body`로 보여 주고,
			누르면 `url`(예: `/meetings/12`)을 엽니다. 같은 `tag`(회식마다 하나)의 알림은 새 알림으로 바뀝니다.

			- 지원하는 푸시 서버(Chrome·Firefox·Safari·Edge)가 아니거나 https가 아니면 400 `PUSH_400_2`입니다.
			- 키 형식이 틀리면 400 `PUSH_400_1`입니다.
			""")
	@PutMapping("/subscription")
	public ApiResponse<Void> subscribe(@CurrentUser Long userId, @Valid @RequestBody PushSubscriptionRequest request) {
		pushSubscriptionService.subscribe(userId, request);
		return ApiResponse.ok();
	}

	@Operation(
		summary = "알림 끄기 (구독 삭제)",
		description = "이 사용자의 구독을 지웁니다. 구독이 없어도 성공입니다. 회식방별로 끄는 기능은 없습니다.")
	@DeleteMapping("/subscription")
	public ApiResponse<Void> unsubscribe(@CurrentUser Long userId) {
		pushSubscriptionService.unsubscribe(userId);
		return ApiResponse.ok();
	}
}
