package com.hoesikday.backend.room.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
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

/**
 * 회식 확정·확정 취소 (방장만, 공식·번개 모두).
 * 확정된 동안은 날짜·장소 후보 추가·삭제와 투표가 잠긴다 (투표 쪽에서 {@link Room#isConfirmed()}로 확인한다).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoomConfirmationService {

	private final RoomAccess roomAccess;
	private final DateOptionRepository dateOptionRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final Clock clock;
	private final ApplicationEventPublisher eventPublisher;

	/**
	 * 날짜와 장소를 확정한다. 이미 확정돼 있으면 새 날짜·장소로 바꾼다.
	 * 필수 멤버가 안 되는 날이나 표가 적은 장소도 확정할 수 있다 (고르는 화면에서 보여 주기만 한다).
	 *
	 * @throws RoomException 참여 중이 아니면 404, 방장이 아니면 403, 지난 날짜면 400
	 * @throws VoteException 이 회식의 날짜·장소 후보가 아니면(삭제된 후보 포함) 404
	 */
	@Transactional
	public void confirm(Long userId, Long roomId, Long dateOptionId, Long venueCandidateId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		RoomAccess.requireHost(me);
		Room room = me.getRoom();
		DateOption dateOption = dateOptionRepository.findById(dateOptionId)
			.filter(option -> option.getRoom().getId().equals(room.getId()))
			.orElseThrow(() -> new VoteException(VoteErrorCode.DATE_OPTION_NOT_FOUND));
		VenueCandidate venue = venueCandidateRepository.findById(venueCandidateId)
			.filter(candidate -> candidate.getRoom().getId().equals(room.getId()))
			.orElseThrow(() -> new VoteException(VoteErrorCode.VENUE_CANDIDATE_NOT_FOUND));
		// 후보로 올릴 때는 오늘 이후였어도 시간이 지나 지난 날짜가 됐을 수 있다. 지난 날짜로 확정하면 바로 "완료"가 된다
		if (dateOption.getDate().isBefore(LocalDate.now(clock))) {
			throw new RoomException(RoomErrorCode.CONFIRM_PAST_DATE);
		}
		boolean wasConfirmed = room.isConfirmed();
		boolean sameAsBefore = wasConfirmed && dateOption.getId().equals(room.confirmedDateOptionId())
			&& venue.getId().equals(room.getConfirmedVenue().getId());
		room.confirm(dateOption, venue, LocalDateTime.now(clock));
		eventPublisher.publishEvent(RoomChangedEvent.of(roomId, RoomEventType.CONFIRMATION_CHANGED));
		// 같은 날짜·장소로 다시 확정하면 바뀐 게 없으니 알리지 않는다
		if (!sameAsBefore) {
			eventPublisher.publishEvent(
				new RoomConfirmationChangedEvent(roomId, userId, wasConfirmed ? Change.CHANGED : Change.CONFIRMED));
		}
	}

	/**
	 * 확정을 취소한다. 날짜·장소 투표가 다시 열리고, 그동안의 투표는 그대로 남는다.
	 * 확정 전이어도 성공으로 본다 (같은 요청을 다시 보내도 결과가 같다).
	 *
	 * @throws RoomException 참여 중이 아니면 404, 방장이 아니면 403
	 */
	@Transactional
	public void cancel(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		RoomAccess.requireHost(me);
		boolean wasConfirmed = me.getRoom().isConfirmed();
		me.getRoom().cancelConfirmation();
		eventPublisher.publishEvent(RoomChangedEvent.of(roomId, RoomEventType.CONFIRMATION_CHANGED));
		// 확정 전이었으면 취소된 게 없으니 알리지 않는다
		if (wasConfirmed) {
			eventPublisher.publishEvent(new RoomConfirmationChangedEvent(roomId, userId, Change.CANCELED));
		}
	}
}
