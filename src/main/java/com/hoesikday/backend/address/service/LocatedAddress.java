package com.hoesikday.backend.address.service;

import static java.util.Objects.requireNonNull;

import org.locationtech.jts.geom.Point;

/** 집·회사로 저장하는 주소와 좌표. 예전 데이터는 식별값·좌표가 null 가능 */
public record LocatedAddress(String roadAddress, String addressKey, Point location) {

	/** 집·회사 도로명 주소의 공통 최대 길이 */
	public static final int ROAD_ADDRESS_MAX_LENGTH = 200;

	public LocatedAddress {
		requireNonNull(roadAddress, "roadAddress는 필수입니다.");
	}

	/** 주소가 없으면 null */
	public static LocatedAddress stored(String roadAddress, String addressKey, Point location) {
		return roadAddress == null ? null : new LocatedAddress(roadAddress, addressKey, location);
	}

	boolean canReuseFor(String key) {
		return location != null && key.equals(addressKey);
	}
}
