package com.hoesikday.backend.user.entity;

import static java.util.Objects.requireNonNullElse;

import com.hoesikday.backend.global.entity.BaseTimeEntity;
import com.hoesikday.backend.transit.entity.SubwayStation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.SQLRestriction;

@Getter
@Entity
@Table(
	name = "users",
	uniqueConstraints = @UniqueConstraint(
		name = "uk_users_social",
		columnNames = {"social_provider", "social_provider_id"}
	),
	indexes = @Index(name = "idx_users_home_station_id", columnList = "home_station_id")
)
@SQLRestriction("deleted_at IS NULL")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseTimeEntity {

	/** 사용자 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 근처역 (FK: home_station_id) */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "home_station_id")
	private SubwayStation homeStation;

	/** 이름 */
	@ColumnDefault("''")
	@Column(name = "name", length = 20, nullable = false)
	private String name;

	/** 집 주소 유형 (ADD/STA) */
	@Enumerated(EnumType.STRING)
	@ColumnDefault("'ADD'")
	@Column(name = "home_type", length = 10, nullable = false)
	private HomeType homeType;

	/** 도로명 주소 */
	@Column(name = "home_road_address", length = 200)
	private String homeRoadAddress;

	/** 집 좌표 (위도, 경도) */
	@Column(name = "home_location", length = 100)
	private String homeLocation;

	/** 못 먹는 음식 */
	@ColumnDefault("''")
	@Column(name = "diet_tags", length = 200, nullable = false)
	private String dietTags;

	/** 못 먹는 음식 기타 */
	@Column(name = "diet_note", length = 100)
	private String dietNote;

	/** 음주 여부 */
	@ColumnDefault("false")
	@Column(name = "drinks", nullable = false)
	private boolean drinks;

	/** 회사 도로명 주소 */
	@ColumnDefault("''")
	@Column(name = "office_road_address", length = 200, nullable = false)
	private String officeRoadAddress;

	/** 회사 좌표 (위도, 경도) */
	@ColumnDefault("''")
	@Column(name = "office_location", length = 100, nullable = false)
	private String officeLocation;

	/** 소셜 로그인 종류 */
	@Column(name = "social_provider", length = 20)
	private String socialProvider;

	/** 소셜 로그인 ID */
	@Column(name = "social_provider_id", length = 100)
	private String socialProviderId;

	/** 삭제일시 (soft delete) */
	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	private User(SubwayStation homeStation, String name, HomeType homeType, String homeRoadAddress,
		String homeLocation, String dietTags, String dietNote, Boolean drinks,
		String officeRoadAddress, String officeLocation, String socialProvider, String socialProviderId) {
		this.homeStation = homeStation;
		this.name = requireNonNullElse(name, "");
		this.homeType = requireNonNullElse(homeType, HomeType.ADD);
		this.homeRoadAddress = homeRoadAddress;
		this.homeLocation = homeLocation;
		this.dietTags = requireNonNullElse(dietTags, "");
		this.dietNote = dietNote;
		this.drinks = requireNonNullElse(drinks, false);
		this.officeRoadAddress = requireNonNullElse(officeRoadAddress, "");
		this.officeLocation = requireNonNullElse(officeLocation, "");
		this.socialProvider = socialProvider;
		this.socialProviderId = socialProviderId;
	}

	public void delete() {
		this.deletedAt = LocalDateTime.now();
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}
}
