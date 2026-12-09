package com.hoesikday.backend.room.event;

/**
 * 회식방 실시간 이벤트 종류. 화면은 종류를 받으면 해당 API를 다시 부른다 (이벤트에 데이터를 담지 않는다).
 * <p>
 * 데이터를 담지 않는 이유: 응답이 사람마다 다르다 (내 귀가·막차, 삭제 권한, 익명 투표). 데이터를 이벤트에 담으면
 * 기존 API와 같은 규칙을 두 곳에서 지켜야 한다.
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

	/** 회식방 삭제 → 회식 목록으로. 보낸 뒤 이 방의 연결을 모두 닫는다 */
	ROOM_DELETED
}
