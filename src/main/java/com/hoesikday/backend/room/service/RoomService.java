package com.hoesikday.backend.room.service;

import com.hoesikday.backend.room.code.InviteCodes;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.entity.MemberRole;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.repository.RoomRepository;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.user.exception.UserErrorCode;
import com.hoesikday.backend.user.exception.UserException;
import com.hoesikday.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoomService {

	/** 초대 코드가 겹칠 때 다시 만드는 최대 횟수 (8.5 × 10^11 가지라 사실상 한 번에 끝난다) */
	static final int CODE_MAX_ATTEMPTS = 5;

	private final RoomRepository roomRepository;
	private final RoomMemberRepository roomMemberRepository;
	private final UserRepository userRepository;

	/**
	 * 회식을 만들고 만든 사람을 방장으로 참여시킨다.
	 * 회사 주소는 방장의 이 회식 회사가 되고, 내 정보 회사가 비어 있으면 내 정보에도 저장한다.
	 * 술 여부는 이 회식에만 저장한다 (내 정보의 음주 여부는 그대로).
	 */
	@Transactional
	public CreateRoomResponse create(Long userId, CreateRoomRequest request) {
		User host = findUser(userId);
		String officeRoadAddress = request.officeRoadAddress().strip();
		// 좌표 조회 연동 전까지 회사 좌표는 비워 둔다
		Point officeLocation = null;

		Room room = roomRepository.save(Room.builder()
			.host(host)
			.code(newInviteCode())
			.type(request.type())
			.title(request.title().strip())
			.officeRoadAddress(officeRoadAddress)
			.officeLocation(officeLocation)
			.timeStart(request.startTime())
			.duration(request.duration())
			// 예산은 공식 회식만 정한다 (시안: 번개는 예산 칸이 없다)
			.budgetPerPerson(request.type() == RoomType.OFFICIAL ? request.budgetPerPerson() : null)
			.build());

		roomMemberRepository.save(RoomMember.builder()
			.user(host)
			.room(room)
			.role(MemberRole.HOST)
			.officeRoadAddress(officeRoadAddress)
			.officeLocation(officeLocation)
			// 술 여부는 회식마다 따로 저장한다. 보내지 않으면 내 정보의 음주 여부를 이 회식의 값으로 쓴다
			.drinks(request.drinks() == null ? host.isDrinks() : request.drinks())
			.build());

		fillOfficeIfEmpty(host, officeRoadAddress, officeLocation);
		return new CreateRoomResponse(room.getId(), room.getCode());
	}

	/** 내 정보 회사가 비어 있을 때만 이 회식의 회사로 채운다. 이미 있으면 바꾸지 않는다 (내 정보 화면에서만 바꾼다) */
	private static void fillOfficeIfEmpty(User user, String roadAddress, Point location) {
		if (user.getOfficeRoadAddress() == null) {
			user.changeOffice(roadAddress, location);
		}
	}

	private String newInviteCode() {
		for (int attempt = 0; attempt < CODE_MAX_ATTEMPTS; attempt++) {
			String code = InviteCodes.generate();
			if (!roomRepository.existsByCodeIncludingDeleted(code)) {
				return code;
			}
		}
		throw new IllegalStateException("초대 코드를 만들지 못했습니다.");
	}

	private User findUser(Long userId) {
		return userRepository.findById(userId).orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND));
	}
}
