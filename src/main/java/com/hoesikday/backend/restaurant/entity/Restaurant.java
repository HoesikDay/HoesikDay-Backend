package com.hoesikday.backend.restaurant.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 음식점
 */
@Getter
@Entity
@Table(
	name = "restaurants",
	uniqueConstraints = @UniqueConstraint(name = "uk_restaurants_license_no", columnNames = "license_no")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Restaurant extends BaseTimeEntity {

	/** 음식점 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 관리번호 (공공데이터 인허가 관리번호) */
	@Column(name = "license_no", length = 40, nullable = false)
	private String licenseNo;

	/** 이름 */
	@Column(name = "display_name", length = 200, nullable = false)
	private String displayName;

	/** 업종 */
	@Column(name = "category", length = 20, nullable = false)
	private String category;

	/** 음식점 좌표 (위도, 경도) */
	@Column(name = "location", length = 100, nullable = false)
	private String location;

	/** 카카오 장소 ID (카카오 지도와 매칭된 경우에만 존재) */
	@Column(name = "kakao_place_id", length = 20)
	private String kakaoPlaceId;

	@Builder
	private Restaurant(String licenseNo, String displayName, String category, String location, String kakaoPlaceId) {
		this.licenseNo = requireNonNull(licenseNo, "licenseNo는 필수입니다.");
		this.displayName = requireNonNull(displayName, "displayName은 필수입니다.");
		this.category = requireNonNull(category, "category는 필수입니다.");
		this.location = requireNonNull(location, "location은 필수입니다.");
		this.kakaoPlaceId = kakaoPlaceId;
	}
}
