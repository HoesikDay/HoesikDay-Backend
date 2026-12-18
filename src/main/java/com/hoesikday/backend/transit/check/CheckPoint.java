package com.hoesikday.backend.transit.check;

/**
 * 가상 회식방의 한 지점 (회사, 후보 가게, 집)
 *
 * @param room 방 번호 (1부터)
 * @param role 지점의 역할
 * @param name 확인용 이름 (가게 이름 또는 "강남 근처 회사")
 */
public record CheckPoint(int room, Role role, String name, double latitude, double longitude) {

	public enum Role {
		OFFICE,
		VENUE,
		HOME
	}
}
