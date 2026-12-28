package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.vote.exception.VoteErrorCode;
import com.hoesikday.backend.vote.exception.VoteException;

/**
 * 날짜 투표와 장소 투표의 공통 규칙.
 * canAddCandidatesNow는 음식점 검색·동네 가게도 같은 권한을 보여주도록 공개
 */
public final class VoteRules {

	private VoteRules() {
	}

	/** 공식 회식은 방장만, 번개는 참여자 전원, 확정된 동안은 모두 불가. 응답의 canAdd 값 */
	public static boolean canAddCandidatesNow(RoomMember member) {
		return isOpen(member.getRoom()) && canAddCandidates(member);
	}

	/** 공식 회식은 방장만, 번개는 참여자 전원 가능 */
	static boolean canAddCandidates(RoomMember member) {
		return member.getRoom().getType() == RoomType.FLASH || member.isHost();
	}

	static void requireCanAddCandidates(RoomMember member) {
		if (!canAddCandidates(member)) {
			throw new RoomException(RoomErrorCode.HOST_ONLY);
		}
	}

	/** 확정된 회식은 잠금, 확정을 취소하면 해제 */
	static boolean isOpen(Room room) {
		return !room.isConfirmed();
	}

	static void requireOpen(Room room) {
		if (!isOpen(room)) {
			throw new VoteException(VoteErrorCode.ROOM_CONFIRMED);
		}
	}

	/** 불참 중에는 투표·변경·취소 불가. 기존 투표는 보관하고 집계에서만 제외 */
	static void requireAttending(RoomMember member) {
		if (!member.isAttending()) {
			throw new VoteException(VoteErrorCode.NOT_ATTENDING);
		}
	}
}
