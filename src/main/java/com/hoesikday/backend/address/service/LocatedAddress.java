package com.hoesikday.backend.address.service;

import static java.util.Objects.requireNonNull;

import org.locationtech.jts.geom.Point;

/**
 * 좌표까지 확인한 주소 (집·회사로 저장하는 값 묶음).
 * 엔티티에서 꺼낼 때는 예전 데이터라 식별값·좌표가 null일 수 있다.
 *
 * @param roadAddress 도로명 주소 (화면 표시용)
 * @param addressKey  주소 검색 결과의 식별값 ({@link com.hoesikday.backend.address.client.BuildingKey#value()}).
 *                    화면이 미리 채운 주소를 그대로 다시 보낼 수 있게 함께 저장한다
 * @param location    위도·경도 (WGS84)
 */
public record LocatedAddress(String roadAddress, String addressKey, Point location) {

	public LocatedAddress {
		requireNonNull(roadAddress, "roadAddress는 필수입니다.");
	}

	/** 저장된 주소에서 꺼낸 값. 주소가 없으면 null */
	public static LocatedAddress stored(String roadAddress, String addressKey, Point location) {
		return roadAddress == null ? null : new LocatedAddress(roadAddress, addressKey, location);
	}

	/** 같은 식별값이고 좌표가 있으면 다시 조회하지 않고 이 좌표를 쓸 수 있다 */
	boolean canReuseFor(String key) {
		return location != null && key.equals(addressKey);
	}
}
