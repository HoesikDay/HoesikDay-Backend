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

@Tag(name = "회식방 실시간", description = "회식방의 바뀐 종류를 SSE로 수신")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms/{roomId}/events")
public class RoomEventController {

	private final RoomAccess roomAccess;
	private final RoomEventHub roomEventHub;

	@Operation(
		summary = "회식방 실시간 구독 (SSE)",
		description = """
			- 참여자만 가능, 회식방이 바뀌면 바뀐 종류를 SSE로 수신
			- `Authorization` 헤더가 필요해 브라우저 기본 EventSource 대신 fetch 기반 SSE(예: `@microsoft/fetch-event-source`)로 연결
			- 연결되면 `CONNECTED` 이벤트 1회, 이후 약 25초마다 주석 줄(`:heartbeat`) 수신
			- 이벤트는 데이터 없이 종류만 포함, 받으면 아래 API 재호출
			  (`event: VENUE_CANDIDATES_CHANGED`, `data: {"type":"VENUE_CANDIDATES_CHANGED"}`)

			| type | 언제 | 다시 부를 API |
			|---|---|---|
			| `ROOM_UPDATED` | 회식방 수정(이름·회사·시간·예산·익명), 필수 지정 | 회식 상세, 이동 시간, 추천 동네 |
			| `MEMBERS_CHANGED` | 참여, 나가기, 이 회식의 회사·술·참석 변경, 멤버의 집 변경 | 회식 상세, 날짜·장소 후보, 이동 시간, 추천 동네 |
			| `DATE_OPTIONS_CHANGED` | 날짜 후보 추가·삭제, 투표·취소 | 날짜 후보 |
			| `VENUE_CANDIDATES_CHANGED` | 장소 후보 추가·삭제, 투표·취소 | 장소 후보, 이동 시간 |
			| `CONFIRMATION_CHANGED` | 확정·확정 바꾸기·확정 취소 | 회식 상세, 날짜·장소 후보 |
			| `ROOM_DELETED` | 회식방 삭제 | (회식 목록으로 이동) |

			- 바꾼 본인도 수신, 실패한 요청은 이벤트 없음
			- 30분 뒤 서버가 연결 종료. 끊긴 동안의 이벤트는 다시 보내지 않으므로, **재연결 후 화면 데이터를 전부 다시 조회**
			- 나가면 본인 연결 종료, 회식방이 삭제되면 `ROOM_DELETED` 전송 후 모든 연결 종료

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			""")
	@GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter subscribe(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		roomAccess.activeMember(roomId, userId);
		return roomEventHub.subscribe(roomId, userId);
	}
}
