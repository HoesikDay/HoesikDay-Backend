package com.hoesikday.backend.address.dto;

import com.hoesikday.backend.address.client.JusoAddress;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "주소 검색 결과 한 건")
public record AddressResponse(
	@Schema(description = "도로명 주소", example = "서울특별시 강남구 테헤란로 152")
	String roadAddress,

	@Schema(description = "지번 주소", example = "서울특별시 강남구 역삼동 737 강남파이낸스센터")
	String jibunAddress,

	@Schema(description = "법정동·읍·면", example = "역삼동")
	String dong,

	@Schema(description = "건물명 (없으면 null)", example = "강남파이낸스센터", nullable = true)
	String buildingName,

	@Schema(description = "우편번호", example = "06236")
	String zipCode,

	@Schema(description = "주소 식별값. 집·회사 주소로 저장할 때 이 값을 보낸다 (서버가 좌표를 조회한다)",
		example = "1168010100-116803122010-0-152-0")
	String addressKey
) {

	public static AddressResponse of(JusoAddress address) {
		return new AddressResponse(address.roadAddress(), address.jibunAddress(), address.dong(),
			address.buildingName(), address.zipCode(), address.buildingKey().value());
	}
}
