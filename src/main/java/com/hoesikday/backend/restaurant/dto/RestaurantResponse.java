package com.hoesikday.backend.restaurant.dto;

import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.restaurant.repository.RestaurantRepository.RestaurantSearchRow;
import com.hoesikday.backend.transit.dto.StationSummaryResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "음식점 검색 결과 한 건")
public record RestaurantResponse(
	@Schema(description = "음식점 ID. 장소 후보로 올릴 때 restaurantId로 보낸다", example = "1024")
	Long restaurantId,

	@Schema(description = "가게 이름", example = "역삼 숯불갈비")
	String name,

	@Schema(description = """
		종류: MEAT(고기/구이), KOREAN(한식), CHINESE(중식), JAPANESE(일식/이자카야), WESTERN(양식), PUB(호프/펍),
		SEAFOOD(해산물), ETC(기타)""", example = "MEAT")
	RestaurantCategory category,

	@Schema(description = "도로명 주소 (원본에 없으면 null)", example = "서울특별시 강남구 테헤란로 152", nullable = true)
	String roadAddress,

	@Schema(description = "가까운 역 (2km 안에 없으면 null)", nullable = true)
	StationSummaryResponse nearestStation,

	@Schema(description = """
		기준 위치에서의 직선 거리 (미터). 음식점 검색은 회식 회사에서 (회식에 회사 좌표가 없으면 null),
		동네 음식점 목록은 기준 역에서""", example = "350",
		nullable = true)
	Integer distanceMeters,

	@Schema(description = "이 회식에 이미 후보로 올린 가게인지 (다시 올리면 409)", example = "false")
	boolean added
) {

	public static RestaurantResponse of(RestaurantSearchRow row, boolean added) {
		StationSummaryResponse station = row.getStationId() == null ? null
			: new StationSummaryResponse(row.getStationId(), row.getStationName());
		Integer distance = row.getDistanceMeters() == null ? null : (int) Math.round(row.getDistanceMeters());
		return new RestaurantResponse(row.getId(), row.getName(), RestaurantCategory.valueOf(row.getCategory()),
			row.getRoadAddress(), station, distance, added);
	}
}
