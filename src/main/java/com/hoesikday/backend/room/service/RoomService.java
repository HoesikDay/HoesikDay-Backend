package com.hoesikday.backend.room.service;

import com.hoesikday.backend.address.service.AddressLocator;
import com.hoesikday.backend.address.service.LocatedAddress;
import com.hoesikday.backend.room.code.InviteCodes;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.InvitePreviewResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.JoinRoomResponse;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.dto.UpdateRoomRequest;
import com.hoesikday.backend.room.event.RoomChangedEvent;
import com.hoesikday.backend.room.event.RoomEventType;
import com.hoesikday.backend.room.event.RoomMemberLeftEvent;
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
import com.hoesikday.backend.vote.repository.DateOptionRepository;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoomService {

	/** 초대 코드가 겹칠 때 다시 만드는 최대 횟수 */
	static final int CODE_MAX_ATTEMPTS = 5;

	private final RoomRepository roomRepository;
	private final RoomMemberRepository roomMemberRepository;
	private final UserRepository userRepository;
	private final DateOptionRepository dateOptionRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final RoomAccess roomAccess;
	private final ApplicationEventPublisher eventPublisher;
	private final AddressLocator addressLocator;

	/** 만든 사람을 방장으로 저장. 내 정보 회사가 비어 있으면 회식 회사를 내 정보에도 저장 */
	@Transactional
	public CreateRoomResponse create(Long userId, CreateRoomRequest request) {
		User host = findUser(userId);
		// 내 정보 회사를 그대로 골랐으면 저장된 좌표 재사용
		LocatedAddress office = addressLocator.locate(request.officeRoadAddress(), request.officeAddressKey(), host.office());

		Room room = roomRepository.save(Room.builder()
			.host(host)
			.code(newInviteCode())
			.type(request.type())
			.title(request.title().strip())
			.officeRoadAddress(office.roadAddress())
			.officeAddressKey(office.addressKey())
			.officeLocation(office.location())
			.timeStart(request.startTime())
			.duration(request.duration())
			// 예산은 공식 회식만 저장
			.budgetPerPerson(request.type() == RoomType.OFFICIAL ? request.budgetPerPerson() : null)
			.build());

		roomMemberRepository.save(RoomMember.builder()
			.user(host)
			.room(room)
			.role(MemberRole.HOST)
			.officeRoadAddress(office.roadAddress())
			.officeAddressKey(office.addressKey())
			.officeLocation(office.location())
			// 보내지 않으면 내 정보의 음주 여부 사용
			.drinks(request.drinks() == null ? host.isDrinks() : request.drinks())
			.build());

		fillOfficeIfEmpty(host, office);
		return new CreateRoomResponse(room.getId(), room.getCode());
	}

	/** 토큰이 없으면 userId는 null. 확정된 회식이면 후보는 조회 없이 빈 목록 */
	public InvitePreviewResponse preview(String code, Long userId) {
		Room room = findRoomByCode(code);
		Boolean alreadyJoined = userId == null ? null
			: roomMemberRepository.findByRoomAndUserId(room, userId).filter(member -> !member.isLeft()).isPresent();
		boolean confirmed = room.isConfirmed();
		return InvitePreviewResponse.of(room, roomMemberRepository.countByRoomAndLeftAtIsNull(room),
			confirmed ? List.of() : dateOptionRepository.findDatesByRoom(room),
			confirmed ? List.of() : venueCandidateRepository.findPreviewsByRoom(room),
			alreadyJoined);
	}

	/** 나갔던 회식이면 예전 참여 기록을 되살리고, 이번에 고른 회사·술 여부로 변경 */
	@Transactional
	public JoinRoomResponse join(Long userId, String code, JoinRoomRequest request) {
		User user = findUser(userId);
		Room room = findRoomByCode(code);
		boolean drinks = request.drinks() == null ? user.isDrinks() : request.drinks();

		RoomMember existing = roomMemberRepository.findByRoomAndUserId(room, userId).orElse(null);
		if (existing != null && !existing.isLeft()) {
			throw new RoomException(RoomErrorCode.ALREADY_JOINED);
		}
		// 화면이 미리 채운 회사(방장 회사·내 정보 회사)를 그대로 보냈으면 저장된 좌표 재사용
		LocatedAddress office = addressLocator.locate(request.officeRoadAddress(), request.officeAddressKey(),
			room.office(), user.office(), existing == null ? null : existing.office());
		if (existing != null) {
			// (room_id, user_id) 유니크라 새 행 대신 예전 기록 사용 (역할·필수 여부는 유지)
			existing.rejoin();
			existing.changeOffice(office);
			existing.changeDrinks(drinks);
		} else {
			saveNewMember(RoomMember.builder()
				.user(user)
				.room(room)
				.role(MemberRole.MEMBER)
				.officeRoadAddress(office.roadAddress())
				.officeAddressKey(office.addressKey())
				.officeLocation(office.location())
				.drinks(drinks)
				.build());
		}

		fillOfficeIfEmpty(user, office);
		eventPublisher.publishEvent(RoomChangedEvent.of(room.getId(), RoomEventType.MEMBERS_CHANGED));
		return new JoinRoomResponse(room.getId());
	}

	/** 다시 참여할 수 있도록 참여 기록은 유지하고 나간 시각만 저장. 이 회식의 내 투표는 삭제 */
	@Transactional
	public void leave(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		if (me.isHost()) {
			throw new RoomException(RoomErrorCode.HOST_CANNOT_LEAVE);
		}
		me.leave();
		// 투표를 가진 쪽에서 내 투표 삭제
		eventPublisher.publishEvent(new RoomMemberLeftEvent(me.getId()));
		// 커밋 뒤 남은 멤버에게 알리고 나간 사람의 실시간 연결 종료
		eventPublisher.publishEvent(RoomChangedEvent.memberLeft(roomId, userId));
	}

	/** soft delete. 모든 멤버의 목록에서 제외, 초대 링크·상세는 404 */
	@Transactional
	public void delete(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		RoomAccess.requireHost(me);
		me.getRoom().delete();
		eventPublisher.publishEvent(RoomChangedEvent.of(roomId, RoomEventType.ROOM_DELETED));
	}

	/** 보낸 항목만 변경, 내 정보(users)는 유지 */
	@Transactional
	public void updateMyMembership(Long userId, Long roomId, UpdateMyMembershipRequest request) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		if (request.officeRoadAddress() != null || request.officeAddressKey() != null) {
			me.changeOffice(addressLocator.locate(request.officeRoadAddress(), request.officeAddressKey(),
				me.office(), me.getRoom().office(), me.getUser().office()));
		}
		if (request.drinks() != null) {
			me.changeDrinks(request.drinks());
		}
		if (request.attending() != null) {
			me.changeAttending(request.attending());
		}
		eventPublisher.publishEvent(RoomChangedEvent.of(roomId, RoomEventType.MEMBERS_CHANGED));
	}

	/** 보낸 항목만 변경. 회사를 바꿔도 이미 참여한 멤버(방장 포함)의 회사는 유지 */
	@Transactional
	public void update(Long userId, Long roomId, UpdateRoomRequest request) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		RoomAccess.requireHost(me);
		Room room = me.getRoom();
		if (request.getTitle() != null) {
			room.changeTitle(request.getTitle().strip());
		}
		if (request.getOfficeRoadAddress() != null || request.getOfficeAddressKey() != null) {
			room.changeOffice(addressLocator.locate(request.getOfficeRoadAddress(), request.getOfficeAddressKey(),
				room.office(), me.office()));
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
		if (request.getAnonymous() != null) {
			room.changeAnonymous(request.getAnonymous());
		}
		eventPublisher.publishEvent(RoomChangedEvent.of(roomId, RoomEventType.ROOM_UPDATED));
	}

	/** 방장 전용, 공식 회식만 가능 */
	@Transactional
	public void changeRequired(Long userId, Long roomId, Long memberId, boolean required) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		RoomAccess.requireHost(me);
		if (me.getRoom().getType() != RoomType.OFFICIAL) {
			throw new RoomException(RoomErrorCode.REQUIRED_ONLY_OFFICIAL);
		}
		RoomMember target = roomMemberRepository.findById(memberId)
			// 다른 회식의 멤버와 나간 멤버는 제외
			.filter(member -> member.getRoom().getId().equals(roomId) && !member.isLeft())
			.orElseThrow(() -> new RoomException(RoomErrorCode.MEMBER_NOT_FOUND));
		target.changeRequired(required);
		eventPublisher.publishEvent(RoomChangedEvent.of(roomId, RoomEventType.ROOM_UPDATED));
	}

	/** 참여 요청이 동시에 오면 둘 다 저장을 시도하므로, 유니크 제약에 걸린 쪽은 409로 응답 */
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

	/** 내 정보 회사가 비어 있을 때만 저장, 이미 있으면 유지 */
	private static void fillOfficeIfEmpty(User user, LocatedAddress office) {
		if (user.getOfficeRoadAddress() == null) {
			user.changeOffice(office);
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
