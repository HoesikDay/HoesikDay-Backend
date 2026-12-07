package com.hoesikday.backend.room.service;

import com.hoesikday.backend.room.dto.MyRoomMemberResponse;
import com.hoesikday.backend.room.dto.MyRoomResponse;
import com.hoesikday.backend.room.dto.RoomDetailResponse;
import com.hoesikday.backend.room.dto.RoomListFilter;
import com.hoesikday.backend.room.dto.RoomMemberResponse;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomProgress;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.repository.RoomRepository;
import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.service.StationService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 회식 목록과 회식 상세 (조회만) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoomQueryService {

	/**
	 * 홈 목록 순서: 진행 중 → 확정 → 완료.
	 * 진행 중은 최근에 참여한 회식부터, 확정은 가까운 날짜부터, 완료는 최근에 끝난 회식부터 보여준다.
	 */
	private static final Comparator<MyRoomResponse> HOME_ORDER = Comparator
		.comparing(MyRoomResponse::progress)
		.thenComparing(RoomQueryService::dateKey)
		// 같은 날 회식은 이른 시간부터. 진행 중은 날짜가 없으므로 시간으로 다시 섞지 않는다 (null끼리는 같다고 본다)
		.thenComparing(room -> room.confirmedDate() == null ? null : room.startTime(),
			Comparator.nullsLast(Comparator.<LocalTime>naturalOrder()));

	private final RoomRepository roomRepository;
	private final RoomMemberRepository roomMemberRepository;
	private final StationService stationService;
	private final Clock clock;

	/** 내가 참여 중인 회식 (나간 회식·삭제한 회식 제외) */
	public List<MyRoomResponse> getMyRooms(Long userId, RoomListFilter filter) {
		LocalDate today = LocalDate.now(clock);
		// 진행 중끼리는 최근 참여순이다. 정렬이 안정적(stable)인 점을 이용해 먼저 최근 참여순으로 놓고 상태·날짜로 다시 정렬한다
		return roomMemberRepository.findMyActiveMemberships(userId).stream()
			// 참여 시각이 같으면 나중에 저장된 쪽(ID가 큰 쪽)을 최근으로 본다
			.sorted(Comparator.comparing(RoomMember::getJoinedAt).thenComparing(RoomMember::getId).reversed())
			.filter(member -> matches(member, filter))
			.map(member -> MyRoomResponse.of(member, RoomProgress.of(member.getRoom().confirmedDate(), today)))
			.sorted(HOME_ORDER)
			.toList();
	}

	/**
	 * 회식 상세. 지금 참여 중인 사람만 본다.
	 * 참여자가 아니면(나간 사람 포함) 회식이 있어도 404로 답해, 회식 ID만으로 회식이 있는지 알 수 없게 한다.
	 */
	public RoomDetailResponse getRoom(Long userId, Long roomId) {
		Room room = roomRepository.findById(roomId)
			.orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));
		List<RoomMember> members = roomMemberRepository.findActiveMembersWithUser(room);
		RoomMember me = members.stream()
			.filter(member -> member.getUser().getId().equals(userId))
			.findFirst()
			.orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));

		List<RoomMemberResponse> memberResponses = members.stream()
			// 방장 먼저, 그다음 참여한 순서 (Figma 06-01)
			.sorted(Comparator.comparing((RoomMember member) -> !member.isHost())
				.thenComparing(RoomMember::getJoinedAt)
				.thenComparing(RoomMember::getId))
			.map(member -> RoomMemberResponse.of(member, userId))
			.toList();
		RoomProgress progress = RoomProgress.of(room.confirmedDate(), LocalDate.now(clock));
		return RoomDetailResponse.of(room, me.isHost(), progress, memberResponses,
			MyRoomMemberResponse.of(me, homeStationOf(me.getUser().getHomeStation())));
	}

	private static boolean matches(RoomMember member, RoomListFilter filter) {
		return switch (filter) {
			case ALL -> true;
			case HOSTED -> member.isHost();
			case INVITED -> !member.isHost();
		};
	}

	/**
	 * 같은 상태 안에서의 날짜 순서 키. 확정은 가까운 날짜부터(오름차순), 완료는 최근 날짜부터(내림차순)이므로
	 * 완료는 날짜를 거꾸로 센 값을 쓴다. 진행 중은 날짜가 없어 모두 같은 키다 (앞에서 놓은 최근 참여순이 유지된다).
	 */
	private static long dateKey(MyRoomResponse room) {
		if (room.confirmedDate() == null) {
			return 0;
		}
		long epochDay = room.confirmedDate().toEpochDay();
		return room.progress() == RoomProgress.DONE ? -epochDay : epochDay;
	}

	/** 집 근처역을 역 검색 결과와 같은 형식(같은 이름·지역 묶음)으로. 근처역이 없으면 null */
	private StationSearchResponse homeStationOf(SubwayStation station) {
		return station == null ? null : StationSearchResponse.of(stationService.groupOf(station));
	}
}
