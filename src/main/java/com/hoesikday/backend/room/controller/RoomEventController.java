package com.hoesikday.backend.room.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.room.realtime.RoomEventHub;
import com.hoesikday.backend.room.service.RoomAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag(name = "회식방 실시간", description = "회식방이 바뀌면 바뀐 종류를 SSE로 받는다")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms/{roomId}/events")
public class RoomEventController {

	private final RoomAccess roomAccess;
	private final RoomEventHub roomEventHub;

	@Operation(
		summary = "회식방 실시간 구독 (SSE)",
		description = """
			회식방을 보고 있는 동안 연결해 두면, 다른 멤버(또는 내 다른 탭)가 바꾼 것을 **바뀐 종류**로 받습니다.
			**참여 중인 회식**에서만 쓸 수 있습니다 (아니면 404 `ROOM_404`).

			- 인증은 다른 API와 같은 `Authorization: Bearer {토큰}` 헤더입니다. 브라우저 기본 EventSource는 헤더를 보낼 수 없으므로
			  fetch 기반 SSE(예: `@microsoft/fetch-event-source`)로 연결합니다. 토큰을 주소에 넣지 않습니다.
			- 연결되면 `CONNECTED` 이벤트를 한 번 받습니다. 그 뒤 약 25초마다 주석 줄(`:heartbeat`)이 옵니다.
			- 이벤트는 데이터 없이 종류만 옵니다: `event: VENUE_CANDIDATES_CHANGED`, `data: {"type":"VENUE_CANDIDATES_CHANGED"}`.
			  받으면 아래 API를 다시 부릅니다 (응답이 사람마다 달라서 이벤트에 데이터를 담지 않습니다).

			| type | 언제 | 다시 부를 API |
			|---|---|---|
			| `ROOM_UPDATED` | 회식방 수정(이름·회사·시간·예산·익명), 필수 지정 | 회식 상세, 이동 시간, 추천 동네 |
			| `MEMBERS_CHANGED` | 참여, 나가기, 이 회식의 회사·술·참석 변경, 멤버의 집 변경 | 회식 상세, 날짜·장소 후보, 이동 시간, 추천 동네 |
			| `DATE_OPTIONS_CHANGED` | 날짜 후보 추가·삭제, 투표·취소 | 날짜 후보 |
			| `VENUE_CANDIDATES_CHANGED` | 장소 후보 추가·삭제, 투표·취소 | 장소 후보, 이동 시간 |
			| `CONFIRMATION_CHANGED` | 확정·확정 바꾸기·확정 취소 | 회식 상세, 날짜·장소 후보 |
			| `ROOM_DELETED` | 회식방 삭제 | (회식 목록으로 이동) |

			- 바꾼 사람 본인에게도 옵니다. 실패한 요청(권한 없음, 확정 중 잠금 등)은 이벤트가 없습니다.
			- 연결은 30분 뒤 서버가 닫습니다. 끊기면 다시 연결하고, **다시 연결하면 화면 데이터를 전부 다시 불러옵니다**
			  (끊긴 동안의 이벤트를 다시 보내지 않습니다).
			- 나가면 그 사람의 연결이 닫히고, 회식방이 삭제되면 `ROOM_DELETED`를 보낸 뒤 연결이 모두 닫힙니다.
			""")
	@GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter subscribe(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		roomAccess.activeMember(roomId, userId);
		return roomEventHub.subscribe(roomId, userId);
	}
}
