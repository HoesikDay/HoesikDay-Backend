package com.hoesikday.backend.user.entity;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.service.LocatedAddress;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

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

	/** 회사 도로명 주소 최대 길이 (rooms·room_members의 회사 주소도 같은 길이) */
	public static final int OFFICE_ADDRESS_MAX_LENGTH = 200;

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

	/** 집 유형: 근처역(STA) 또는 주소(ADD). 둘 중 하나만 저장한다. 집을 아직 정하지 않았으면 STA이고 근처역·주소 모두 null */
	@Enumerated(EnumType.STRING)
	@ColumnDefault("'STA'")
	@Column(name = "home_type", length = 10, nullable = false)
	private HomeType homeType;

	/** 집 도로명 주소 (homeType = ADD일 때). 본인만 본다 */
	@Column(name = "home_road_address", length = 200)
	private String homeRoadAddress;

	/** 집 주소 식별값 (homeType = ADD일 때, 주소 검색 결과의 addressKey). 내 정보 화면이 같은 주소를 다시 보낼 때 쓴다 */
	@Column(name = "home_address_key", length = BuildingKey.MAX_LENGTH)
	private String homeAddressKey;

	/** 집 좌표 (homeType = ADD일 때, WGS84, x = 경도, y = 위도) */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "home_location", columnDefinition = "geography(Point, 4326)")
	private Point homeLocation;

	/** 못 먹는 음식 (없으면 빈 목록, 컬럼에는 "SEAFOOD,PORK" 형식) */
	@Convert(converter = DietTagsConverter.class)
	@ColumnDefault("''")
	@Column(name = "diet_tags", length = 200, nullable = false)
	private Set<DietTag> dietTags;

	/** 못 먹는 음식 기타 */
	@Column(name = "diet_note", length = DIET_NOTE_MAX_LENGTH)
	private String dietNote;

	/** 음주 여부 기본값 (기본값: 마셔요). 회식마다의 술 여부는 RoomMember.drinks이고, 이 값은 다음 회식에 미리 채운다 */
	@ColumnDefault("true")
	@Column(name = "drinks", nullable = false)
	private boolean drinks;

	/**
	 * 내 정보 회사 도로명 주소 (아직 입력하지 않았으면 null). 다음 회식에서 미리 채우는 기본값이다.
	 * 실제 이동 시간 계산은 회식마다의 회사(RoomMember.officeRoadAddress)로 한다.
	 * 비어 있을 때 처음 만들거나 참여한 회식의 회사로 채우고, 이후에는 내 정보 수정에서만 바뀐다
	 */
	@Column(name = "office_road_address", length = OFFICE_ADDRESS_MAX_LENGTH)
	private String officeRoadAddress;

	/** 회사 주소 식별값 (주소 검색 결과의 addressKey). 회식 참여 화면이 회사를 미리 채울 때 함께 준다. 예전 데이터는 null */
	@Column(name = "office_address_key", length = BuildingKey.MAX_LENGTH)
	private String officeAddressKey;

	/** 회사 좌표 (WGS84, x = 경도, y = 위도, 아직 입력하지 않았으면 null. 예전 데이터는 주소만 있고 null일 수 있다) */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "office_location", columnDefinition = "geography(Point, 4326)")
	private Point officeLocation;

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
	 * 이름·취향을 바꾼다. 집과 회사는 따로 바꾼다 ({@link #chooseHomeStation}, {@link #chooseHomeAddress}, {@link #changeOffice}).
	 *
	 * @param dietTags 못 먹는 음식 (없으면 빈 목록)
	 */
	public void updateProfile(String name, Set<DietTag> dietTags, String dietNote, boolean drinks) {
		this.name = requireNonNull(name, "name은 필수입니다.");
		// 새 Set으로 바꿔 넣는다: 컨버터 필드는 Set 안을 고치면 Hibernate가 변경을 놓칠 수 있다
		Set<DietTag> tags = requireNonNullElse(dietTags, Set.of());
		this.dietTags = Collections.unmodifiableSet(
			tags.isEmpty() ? EnumSet.noneOf(DietTag.class) : EnumSet.copyOf(tags));
		this.dietNote = dietNote;
		this.drinks = drinks;
	}

	/** 집을 근처역으로 정한다. 집 주소는 지운다 (근처역·주소 중 하나만 저장) */
	public void chooseHomeStation(SubwayStation station) {
		this.homeType = HomeType.STA;
		this.homeStation = requireNonNull(station, "station은 필수입니다.");
		this.homeRoadAddress = null;
		this.homeAddressKey = null;
		this.homeLocation = null;
	}

	/** 집을 주소로 정한다. 근처역은 지운다 (근처역·주소 중 하나만 저장) */
	public void chooseHomeAddress(LocatedAddress address) {
		this.homeType = HomeType.ADD;
		this.homeStation = null;
		this.homeRoadAddress = address.roadAddress();
		this.homeAddressKey = requireNonNull(address.addressKey(), "addressKey는 필수입니다.");
		this.homeLocation = requireNonNull(address.location(), "location은 필수입니다.");
	}

	/** 집을 지운다 (아직 정하지 않은 상태) */
	public void clearHome() {
		this.homeType = HomeType.STA;
		this.homeStation = null;
		this.homeRoadAddress = null;
		this.homeAddressKey = null;
		this.homeLocation = null;
	}

	/** 내 정보의 회사 주소를 바꾼다 */
	public void changeOffice(LocatedAddress office) {
		this.officeRoadAddress = office.roadAddress();
		this.officeAddressKey = requireNonNull(office.addressKey(), "addressKey는 필수입니다.");
		this.officeLocation = requireNonNull(office.location(), "location은 필수입니다.");
	}

	/** 집 주소 (homeType = ADD가 아니면 null) */
	public LocatedAddress homeAddress() {
		return LocatedAddress.stored(homeRoadAddress, homeAddressKey, homeLocation);
	}

	/** 내 정보 회사 (아직 없으면 null) */
	public LocatedAddress office() {
		return LocatedAddress.stored(officeRoadAddress, officeAddressKey, officeLocation);
	}

	public void delete() {
		this.deletedAt = LocalDateTime.now();
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}
}
