package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.vote.exception.VoteErrorCode;
import com.hoesikday.backend.vote.exception.VoteException;
import java.util.Comparator;

/** 날짜 투표와 장소 투표가 같이 쓰는 규칙 */
final class VoteRules {

	/** 멤버 목록 순서: 방장 먼저, 그다음 참여한 순서 (회식 상세와 같다) */
	static final Comparator<RoomMember> MEMBER_ORDER = Comparator
		.comparing((RoomMember member) -> !member.isHost())
		.thenComparing(RoomMember::getJoinedAt)
		.thenComparing(RoomMember::getId);

	private VoteRules() {
	}

	/** 후보(날짜·장소)를 올릴 수 있는지: 공식 회식은 방장만, 번개는 참여자 전원 */
	static boolean canAddCandidates(RoomMember member) {
		return member.getRoom().getType() == RoomType.FLASH || member.isHost();
	}

	/** @throws RoomException 공식 회식에서 방장이 아니면 403 ROOM_403_2 */
	static void requireCanAddCandidates(RoomMember member) {
		if (!canAddCandidates(member)) {
			throw new RoomException(RoomErrorCode.HOST_ONLY);
		}
	}

	/**
	 * 불참(attending=false) 중에는 투표·변경·취소를 할 수 없다. 이미 한 투표는 보관하고 집계에서만 뺀다.
	 *
	 * @throws VoteException 409 VOTE_409_3
	 */
	static void requireAttending(RoomMember member) {
		if (!member.isAttending()) {
			throw new VoteException(VoteErrorCode.NOT_ATTENDING);
		}
	}
}
