package com.hoesikday.backend.room.service;

import com.hoesikday.backend.room.code.InviteCodes;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.InvitePreviewResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.JoinRoomResponse;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.dto.UpdateRoomRequest;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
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
import org.springframework.dao.DataIntegrityViolationException;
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

	/**
	 * 초대 코드로 회식 미리보기를 만든다. 토큰 없이 볼 수 있다.
	 *
	 * @param userId 토큰을 보냈으면 사용자 ID, 아니면 null. 있으면 이미 참여했는지 알려준다
	 * @throws RoomException 없거나 삭제한 회식이면 404
	 */
	public InvitePreviewResponse preview(String code, Long userId) {
		Room room = findRoomByCode(code);
		Boolean alreadyJoined = userId == null ? null
			: roomMemberRepository.findByRoomAndUserId(room, userId).filter(member -> !member.isLeft()).isPresent();
		return InvitePreviewResponse.of(room, roomMemberRepository.countByRoomAndLeftAtIsNull(room), alreadyJoined);
	}

	/**
	 * 초대 코드로 회식에 참여한다. 회사·술 여부는 이 회식에만 저장하고, 내 정보 회사가 비어 있으면 내 정보에도 채운다.
	 * 나갔던 회식이면 예전 참여 기록을 되살리고 이번에 고른 회사·술 여부로 바꾼다.
	 *
	 * @throws RoomException 없거나 삭제한 회식이면 404, 이미 참여 중이면 409
	 */
	@Transactional
	public JoinRoomResponse join(Long userId, String code, JoinRoomRequest request) {
		User user = findUser(userId);
		Room room = findRoomByCode(code);
		String officeRoadAddress = request.officeRoadAddress().strip();
		// 좌표 조회 연동 전까지 회사 좌표는 비워 둔다
		Point officeLocation = null;
		boolean drinks = request.drinks() == null ? user.isDrinks() : request.drinks();

		RoomMember existing = roomMemberRepository.findByRoomAndUserId(room, userId).orElse(null);
		if (existing != null && !existing.isLeft()) {
			throw new RoomException(RoomErrorCode.ALREADY_JOINED);
		}
		if (existing != null) {
			// (room_id, user_id) 유니크라 새 행을 만들 수 없다. 예전 기록을 되살린다 (역할·필수 여부는 그대로)
			existing.rejoin();
			existing.changeOffice(officeRoadAddress, officeLocation);
			existing.changeDrinks(drinks);
		} else {
			saveNewMember(RoomMember.builder()
				.user(user)
				.room(room)
				.role(MemberRole.MEMBER)
				.officeRoadAddress(officeRoadAddress)
				.officeLocation(officeLocation)
				.drinks(drinks)
				.build());
		}

		fillOfficeIfEmpty(user, officeRoadAddress, officeLocation);
		return new JoinRoomResponse(room.getId());
	}

	/**
	 * 회식에서 나간다. 참여 기록은 지우지 않고 나간 시각만 남긴다 (초대 링크로 다시 참여하면 되살린다).
	 * 나가면 목록·상세에서 빠지고 인원에서도 빠진다.
	 *
	 * @throws RoomException 참여 중이 아니면 404, 방장이면 403 (방장은 삭제만 할 수 있다)
	 */
	@Transactional
	public void leave(Long userId, Long roomId) {
		RoomMember me = findActiveMember(roomId, userId);
		if (me.isHost()) {
			throw new RoomException(RoomErrorCode.HOST_CANNOT_LEAVE);
		}
		me.leave();
	}

	/**
	 * 회식을 삭제한다 (soft delete). 모든 멤버의 목록에서 사라지고 초대 링크·상세는 404가 된다.
	 * 정산 기능이 보류라 지금은 정산 여부와 관계없이 삭제할 수 있다.
	 *
	 * @throws RoomException 참여 중이 아니면 404, 방장이 아니면 403
	 */
	@Transactional
	public void delete(Long userId, Long roomId) {
		RoomMember me = findActiveMember(roomId, userId);
		requireHost(me);
		me.getRoom().delete();
	}

	/**
	 * 이 회식의 내 회사·술·참석을 바꾼다. 보낸 항목만 바꾸고, 내 정보(users)는 바꾸지 않는다.
	 * 방장도 자기 회사·술·참석을 여기서 바꾼다.
	 *
	 * @throws RoomException 참여 중이 아니면 404
	 */
	@Transactional
	public void updateMyMembership(Long userId, Long roomId, UpdateMyMembershipRequest request) {
		RoomMember me = findActiveMember(roomId, userId);
		if (request.officeRoadAddress() != null) {
			// 주소가 바뀌면 예전 좌표는 맞지 않으므로 비운다. 좌표 조회 연동 이슈에서 addressKey로 채운다
			me.changeOffice(request.officeRoadAddress().strip(), null);
		}
		if (request.drinks() != null) {
			me.changeDrinks(request.drinks());
		}
		if (request.attending() != null) {
			me.changeAttending(request.attending());
		}
	}

	/**
	 * 회식 설정을 바꾼다 (방장). 보낸 항목만 바꾼다.
	 * 회사를 바꿔도 이미 참여한 멤버(방장 포함)의 회사는 그대로다. 각자의 회사는 이 회식의 내 정보에서 바꾼다.
	 *
	 * @throws RoomException 참여 중이 아니면 404, 방장이 아니면 403
	 */
	@Transactional
	public void update(Long userId, Long roomId, UpdateRoomRequest request) {
		RoomMember me = findActiveMember(roomId, userId);
		requireHost(me);
		Room room = me.getRoom();
		if (request.getTitle() != null) {
			room.changeTitle(request.getTitle().strip());
		}
		if (request.getOfficeRoadAddress() != null) {
			// 주소가 바뀌면 예전 좌표는 맞지 않으므로 비운다. 좌표 조회 연동 이슈에서 addressKey로 채운다
			room.changeOffice(request.getOfficeRoadAddress().strip(), null);
		}
		if (request.getStartTime() != null) {
			room.changeTimeStart(request.getStartTime());
		}
		if (request.getDuration() != null) {
			room.changeDuration(request.getDuration());
		}
		if (request.getBudgetPerPerson() != null) {
			room.changeBudgetPerPerson(request.getBudgetPerPerson().orElse(null));
		}
	}

	/**
	 * 멤버를 필수로 지정하거나 해제한다 (방장, 공식 회식만).
	 *
	 * @throws RoomException 참여 중이 아니면 404, 방장이 아니면 403, 번개 회식이면 400, 대상이 이 회식 멤버가 아니면 404
	 */
	@Transactional
	public void changeRequired(Long userId, Long roomId, Long memberId, boolean required) {
		RoomMember me = findActiveMember(roomId, userId);
		requireHost(me);
		if (me.getRoom().getType() != RoomType.OFFICIAL) {
			throw new RoomException(RoomErrorCode.REQUIRED_ONLY_OFFICIAL);
		}
		RoomMember target = roomMemberRepository.findById(memberId)
			// 다른 회식의 멤버 ID나 나간 멤버는 이 회식의 멤버가 아니다
			.filter(member -> member.getRoom().getId().equals(roomId) && !member.isLeft())
			.orElseThrow(() -> new RoomException(RoomErrorCode.MEMBER_NOT_FOUND));
		target.changeRequired(required);
	}

	/**
	 * 지금 참여 중인 내 참여 기록. 회식이 없거나(삭제 포함) 참여 중이 아니면 404로 답해,
	 * 참여하지 않은 사람은 회식 ID만으로 회식이 있는지 알 수 없게 한다.
	 */
	private RoomMember findActiveMember(Long roomId, Long userId) {
		Room room = roomRepository.findById(roomId)
			.orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));
		return roomMemberRepository.findByRoomAndUserId(room, userId)
			.filter(member -> !member.isLeft())
			.orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));
	}

	private static void requireHost(RoomMember member) {
		if (!member.isHost()) {
			throw new RoomException(RoomErrorCode.HOST_ONLY);
		}
	}

	/** 참여 버튼을 두 번 눌러 요청이 동시에 오면 둘 다 "아직 참여 안 함"으로 보고 저장하려 한다. 유니크 제약에 걸린 쪽은 409로 돌려준다 */
	private void saveNewMember(RoomMember member) {
		try {
			roomMemberRepository.saveAndFlush(member);
		} catch (DataIntegrityViolationException e) {
			throw new RoomException(RoomErrorCode.ALREADY_JOINED);
		}
	}

	private Room findRoomByCode(String code) {
		return roomRepository.findByCode(code).orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));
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
