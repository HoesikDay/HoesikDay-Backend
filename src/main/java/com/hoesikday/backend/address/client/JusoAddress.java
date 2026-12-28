package com.hoesikday.backend.address.client;

public record JusoAddress(
	String roadAddress,
	String jibunAddress,
	String dong,
	String buildingName,
	String zipCode,
	BuildingKey buildingKey
) {
}
