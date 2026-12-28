package com.hoesikday.backend.room.event;

/**
 * 회식방 실시간 이벤트 종류, 화면은 종류를 받으면 해당 API 재호출.
 * 응답이 사람마다 달라(귀가 시간, 삭제 권한, 익명 투표) 데이터는 미포함
 */
public enum RoomEventType {

	/** 회식방 수정(이름·회사·시간·예산·익명), 필수 지정 → 회식 상세, 이동 시간, 추천 동네 */
	ROOM_UPDATED,

	/** 참여, 나가기, 이 회식의 내 회사·술·참석 변경, 멤버의 집 변경 → 회식 상세, 날짜·장소 후보, 이동 시간, 추천 동네 */
	MEMBERS_CHANGED,

	/** 날짜 후보 추가·삭제, 투표·취소 → 날짜 후보 */
	DATE_OPTIONS_CHANGED,

	/** 장소 후보 추가·삭제, 투표·취소 → 장소 후보, 이동 시간 */
	VENUE_CANDIDATES_CHANGED,

	/** 확정·확정 바꾸기·확정 취소 → 회식 상세, 날짜·장소 후보 */
	CONFIRMATION_CHANGED,

	/** 회식방 삭제 → 회식 목록으로 이동. 전송 후 이 방의 연결을 모두 종료 */
	ROOM_DELETED
}
