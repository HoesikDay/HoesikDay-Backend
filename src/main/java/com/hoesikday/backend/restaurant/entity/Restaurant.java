package com.hoesikday.backend.restaurant.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

/** 폐업한 가게는 @SQLRestriction으로 JPA 조회에서 제외. JdbcTemplate을 쓰는 적재기에는 미적용 */
@Getter
@Entity
@SQLRestriction("closed_at IS NULL")
@Table(
	name = "restaurants",
	uniqueConstraints = @UniqueConstraint(name = "uk_restaurants_license_no", columnNames = "license_no")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Restaurant extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 공공데이터 인허가 관리번호 */
	@Column(name = "license_no", length = 40, nullable = false)
	private String licenseNo;

	@Column(name = "display_name", length = 200, nullable = false)
	private String displayName;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", length = 20, nullable = false)
	private RestaurantCategory category;

	/** 원본에 없으면 null */
	@Column(name = "road_address", length = 300)
	private String roadAddress;

	/** WGS84, x = 경도, y = 위도 */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "location", columnDefinition = "geography(Point, 4326)", nullable = false)
	private Point location;

	/** 카카오 지도와 매칭된 경우에만 존재 */
	@Column(name = "kakao_place_id", length = 20)
	private String kakaoPlaceId;

	/**
	 * 폐업 처리 일시, 영업 중이면 null.
	 * 장소 후보가 참조할 수 있어, 원본에서 빠진 가게는 행을 지우지 않고 일시만 기록
	 */
	@Column(name = "closed_at")
	private LocalDateTime closedAt;

	@Builder
	private Restaurant(String licenseNo, String displayName, RestaurantCategory category, String roadAddress,
		Point location, String kakaoPlaceId) {
		this.licenseNo = requireNonNull(licenseNo, "licenseNo는 필수입니다.");
		this.displayName = requireNonNull(displayName, "displayName은 필수입니다.");
		this.category = requireNonNull(category, "category는 필수입니다.");
		this.roadAddress = roadAddress;
		this.location = requireNonNull(location, "location은 필수입니다.");
		this.kakaoPlaceId = kakaoPlaceId;
	}
}
