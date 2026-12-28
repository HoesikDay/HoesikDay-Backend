package com.hoesikday.backend.room.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomProgress;
import com.hoesikday.backend.room.event.RoomChangedEvent;
import com.hoesikday.backend.room.event.RoomConfirmationChangedEvent;
import com.hoesikday.backend.room.event.RoomConfirmationChangedEvent.Change;
import com.hoesikday.backend.room.event.RoomEventType;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.vote.entity.DateOption;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import com.hoesikday.backend.vote.exception.VoteErrorCode;
import com.hoesikday.backend.vote.exception.VoteException;
import com.hoesikday.backend.vote.repository.DateOptionRepository;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회식 확정·취소 (방장 전용). 확정된 동안의 후보·투표 잠금은 투표 쪽에서 Room.isConfirmed()로 확인 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoomConfirmationService {

	private final RoomAccess roomAccess;
	private final DateOptionRepository dateOptionRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final Clock clock;
	private final ApplicationEventPublisher eventPublisher;

	/** 이미 확정돼 있으면 새 날짜·장소로 변경. 필수 멤버가 안 되는 날이나 표가 적은 장소도 확정 가능 */
	@Transactional
	public void confirm(Long userId, Long roomId, Long dateOptionId, Long venueCandidateId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		RoomAccess.requireHost(me);
		Room room = me.getRoom();
		requireNotDone(room);
		DateOption dateOption = dateOptionRepository.findById(dateOptionId)
			.filter(option -> option.getRoom().getId().equals(room.getId()))
			.orElseThrow(() -> new VoteException(VoteErrorCode.DATE_OPTION_NOT_FOUND));
		VenueCandidate venue = venueCandidateRepository.findById(venueCandidateId)
			.filter(candidate -> candidate.getRoom().getId().equals(room.getId()))
			.orElseThrow(() -> new VoteException(VoteErrorCode.VENUE_CANDIDATE_NOT_FOUND));
		// 후보로 올린 뒤 시간이 지나 지난 날짜가 된 경우, 확정하면 바로 "완료"가 되므로 차단
		if (dateOption.getDate().isBefore(LocalDate.now(clock))) {
			throw new RoomException(RoomErrorCode.CONFIRM_PAST_DATE);
		}
		boolean wasConfirmed = room.isConfirmed();
		boolean sameAsBefore = wasConfirmed && dateOption.getId().equals(room.confirmedDateOptionId())
			&& venue.getId().equals(room.getConfirmedVenue().getId());
		room.confirm(dateOption, venue, LocalDateTime.now(clock));
		eventPublisher.publishEvent(RoomChangedEvent.of(roomId, RoomEventType.CONFIRMATION_CHANGED));
		// 같은 날짜·장소로 다시 확정하면 알림 생략
		if (!sameAsBefore) {
			eventPublisher.publishEvent(
				new RoomConfirmationChangedEvent(roomId, userId, wasConfirmed ? Change.CHANGED : Change.CONFIRMED));
		}
	}

	/** 투표가 다시 열리고 기존 투표는 유지. 확정 전에 호출해도 성공, 지난 회식은 취소 불가 */
	@Transactional
	public void cancel(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		RoomAccess.requireHost(me);
		Room room = me.getRoom();
		requireNotDone(room);
		boolean wasConfirmed = room.isConfirmed();
		room.cancelConfirmation();
		eventPublisher.publishEvent(RoomChangedEvent.of(roomId, RoomEventType.CONFIRMATION_CHANGED));
		// 확정 전이었으면 알림 생략
		if (wasConfirmed) {
			eventPublisher.publishEvent(new RoomConfirmationChangedEvent(roomId, userId, Change.CANCELED));
		}
	}

	/** 이미 끝난 회식이 다시 투표 중으로 바뀌고 취소·변경 알림이 가는 것을 방지 */
	private void requireNotDone(Room room) {
		if (RoomProgress.of(room.confirmedDate(), LocalDate.now(clock)) == RoomProgress.DONE) {
			throw new RoomException(RoomErrorCode.CONFIRMATION_CLOSED);
		}
	}
}
