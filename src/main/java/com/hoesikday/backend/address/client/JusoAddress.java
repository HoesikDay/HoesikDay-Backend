package com.hoesikday.backend.address.client;

/**
 * 주소 검색 결과 한 건.
 *
 * @param buildingKey 좌표 조회에 쓰는 건물 식별값
 */
public record JusoAddress(
	String roadAddress,
	String jibunAddress,
	String dong,
	String buildingName,
	String zipCode,
	BuildingKey buildingKey
) {
}
