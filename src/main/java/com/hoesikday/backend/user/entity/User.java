package com.hoesikday.backend.user.entity;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.hoesikday.backend.global.entity.BaseTimeEntity;
import com.hoesikday.backend.transit.entity.SubwayStation;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.SQLRestriction;

/**
 * 사용자
 * <p>
 * 회원가입 없이 기기 토큰({@link DeviceToken})으로 식별한다.
 */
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

	/** 이름 최대 길이 */
	public static final int NAME_MAX_LENGTH = 20;

	/** 못 먹는 음식 기타 메모 최대 길이 */
	public static final int DIET_NOTE_MAX_LENGTH = 100;

	/** 사용자 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 근처역 (FK: home_station_id, 아직 고르지 않았으면 null) */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "home_station_id")
	private SubwayStation homeStation;

	/** 이름 */
	@ColumnDefault("''")
	@Column(name = "name", length = NAME_MAX_LENGTH, nullable = false)
	private String name;

	/** 집 주소 유형 (ADD/STA). 지금은 근처역(STA)만 지원한다 */
	@Enumerated(EnumType.STRING)
	@ColumnDefault("'STA'")
	@Column(name = "home_type", length = 10, nullable = false)
	private HomeType homeType;

	/** 도로명 주소 (homeType = ADD일 때, 주소 검색 이슈에서 사용) */
	@Column(name = "home_road_address", length = 200)
	private String homeRoadAddress;

	/** 집 좌표 (homeType = ADD일 때, 주소 검색 이슈에서 PostGIS 좌표로 바꾼다) */
	@Column(name = "home_location", length = 100)
	private String homeLocation;

	/** 못 먹는 음식 (없으면 빈 목록, 컬럼에는 "SEAFOOD,PORK" 형식) */
	@Convert(converter = DietTagsConverter.class)
	@ColumnDefault("''")
	@Column(name = "diet_tags", length = 200, nullable = false)
	private Set<DietTag> dietTags;

	/** 못 먹는 음식 기타 */
	@Column(name = "diet_note", length = DIET_NOTE_MAX_LENGTH)
	private String dietNote;

	/** 음주 여부 (기본값: 마셔요) */
	@ColumnDefault("true")
	@Column(name = "drinks", nullable = false)
	private boolean drinks;

	/**
	 * 회사 도로명 주소 (회사→회식 장소 이동 시간·경로 안내용, 아직 입력하지 않았으면 null).
	 * 회식을 만들거나 참여할 때 입력한 값이 내 정보의 회사 주소가 된다
	 */
	@Column(name = "office_road_address", length = 200)
	private String officeRoadAddress;

	/** 회사 좌표 (주소 검색 이슈에서 PostGIS 좌표로 바꾼다) */
	@Column(name = "office_location", length = 100)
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
	private User(String name) {
		this.name = requireNonNull(name, "name은 필수입니다.");
		this.homeType = HomeType.STA;
		this.dietTags = Collections.unmodifiableSet(EnumSet.noneOf(DietTag.class));
		this.drinks = true;
	}

	/**
	 * 내 정보를 한 번에 바꾼다 (화면에서 한꺼번에 저장한다).
	 *
	 * @param homeStation 집 근처역 (고르지 않았으면 null)
	 * @param dietTags    못 먹는 음식 (없으면 빈 목록)
	 */
	public void updateProfile(String name, SubwayStation homeStation, Set<DietTag> dietTags, String dietNote,
		boolean drinks) {
		this.name = requireNonNull(name, "name은 필수입니다.");
		this.homeType = HomeType.STA;
		this.homeStation = homeStation;
		// 새 Set으로 바꿔 넣는다: 컨버터 필드는 Set 안을 고치면 Hibernate가 변경을 놓칠 수 있다
		Set<DietTag> tags = requireNonNullElse(dietTags, Set.of());
		this.dietTags = Collections.unmodifiableSet(
			tags.isEmpty() ? EnumSet.noneOf(DietTag.class) : EnumSet.copyOf(tags));
		this.dietNote = dietNote;
		this.drinks = drinks;
	}

	public void delete() {
		this.deletedAt = LocalDateTime.now();
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}
}
