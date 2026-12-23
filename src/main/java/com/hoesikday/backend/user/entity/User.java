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

/** 회원가입 없이 기기 토큰(DeviceToken)으로 식별 */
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

	public static final int NAME_MAX_LENGTH = 20;

	public static final int DIET_NOTE_MAX_LENGTH = 100;

	/** rooms·room_members의 회사 주소도 같은 길이 */
	public static final int OFFICE_ADDRESS_MAX_LENGTH = 200;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 집 근처역 (homeType = STA일 때) */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "home_station_id")
	private SubwayStation homeStation;

	@ColumnDefault("''")
	@Column(name = "name", length = NAME_MAX_LENGTH, nullable = false)
	private String name;

	/** 근처역과 주소 중 하나만 저장. 집을 정하지 않았으면 STA, 둘 다 null */
	@Enumerated(EnumType.STRING)
	@ColumnDefault("'STA'")
	@Column(name = "home_type", length = 10, nullable = false)
	private HomeType homeType;

	/** 집 도로명 주소 (homeType = ADD일 때), 본인에게만 공개 */
	@Column(name = "home_road_address", length = 200)
	private String homeRoadAddress;

	/** 주소 검색 결과의 addressKey. 같은 주소를 다시 보낼 때 저장된 좌표를 재사용하는 용도 */
	@Column(name = "home_address_key", length = BuildingKey.MAX_LENGTH)
	private String homeAddressKey;

	/** WGS84, x = 경도, y = 위도 */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "home_location", columnDefinition = "geography(Point, 4326)")
	private Point homeLocation;

	@Convert(converter = DietTagsConverter.class)
	@ColumnDefault("''")
	@Column(name = "diet_tags", length = 200, nullable = false)
	private Set<DietTag> dietTags;

	/** 못 먹는 음식 직접 입력 */
	@Column(name = "diet_note", length = DIET_NOTE_MAX_LENGTH)
	private String dietNote;

	/** 다음 회식에 미리 채우는 기본값. 회식별 값은 RoomMember.drinks */
	@ColumnDefault("true")
	@Column(name = "drinks", nullable = false)
	private boolean drinks;

	/**
	 * 다음 회식에 미리 채우는 기본값. 이동 시간은 회식별 회사(RoomMember.officeRoadAddress)로 계산.
	 * 비어 있을 때만 회식의 회사로 저장, 이후에는 내 정보 수정에서만 변경
	 */
	@Column(name = "office_road_address", length = OFFICE_ADDRESS_MAX_LENGTH)
	private String officeRoadAddress;

	/** 주소 검색 결과의 addressKey. 예전 데이터는 주소가 있어도 null 가능 */
	@Column(name = "office_address_key", length = BuildingKey.MAX_LENGTH)
	private String officeAddressKey;

	/** WGS84, x = 경도, y = 위도. 예전 데이터는 주소가 있어도 null 가능 */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "office_location", columnDefinition = "geography(Point, 4326)")
	private Point officeLocation;

	@Column(name = "social_provider", length = 20)
	private String socialProvider;

	@Column(name = "social_provider_id", length = 100)
	private String socialProviderId;

	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	private User(String name) {
		this.name = requireNonNull(name, "name은 필수입니다.");
		this.homeType = HomeType.STA;
		this.dietTags = Collections.unmodifiableSet(EnumSet.noneOf(DietTag.class));
		this.drinks = true;
	}

	public void updateProfile(String name, Set<DietTag> dietTags, String dietNote, boolean drinks) {
		this.name = requireNonNull(name, "name은 필수입니다.");
		// 컨버터 필드는 Set 내부를 고치면 Hibernate가 변경을 놓칠 수 있어 새 Set으로 교체
		Set<DietTag> tags = requireNonNullElse(dietTags, Set.of());
		this.dietTags = Collections.unmodifiableSet(
			tags.isEmpty() ? EnumSet.noneOf(DietTag.class) : EnumSet.copyOf(tags));
		this.dietNote = dietNote;
		this.drinks = drinks;
	}

	/** 집을 근처역으로 변경, 집 주소는 삭제 */
	public void chooseHomeStation(SubwayStation station) {
		this.homeType = HomeType.STA;
		this.homeStation = requireNonNull(station, "station은 필수입니다.");
		this.homeRoadAddress = null;
		this.homeAddressKey = null;
		this.homeLocation = null;
	}

	/** 집을 주소로 변경, 근처역은 삭제 */
	public void chooseHomeAddress(LocatedAddress address) {
		this.homeType = HomeType.ADD;
		this.homeStation = null;
		this.homeRoadAddress = address.roadAddress();
		this.homeAddressKey = requireNonNull(address.addressKey(), "addressKey는 필수입니다.");
		this.homeLocation = requireNonNull(address.location(), "location은 필수입니다.");
	}

	public void clearHome() {
		this.homeType = HomeType.STA;
		this.homeStation = null;
		this.homeRoadAddress = null;
		this.homeAddressKey = null;
		this.homeLocation = null;
	}

	public void changeOffice(LocatedAddress office) {
		this.officeRoadAddress = office.roadAddress();
		this.officeAddressKey = requireNonNull(office.addressKey(), "addressKey는 필수입니다.");
		this.officeLocation = requireNonNull(office.location(), "location은 필수입니다.");
	}

	/** homeType = ADD가 아니면 null */
	public LocatedAddress homeAddress() {
		return LocatedAddress.stored(homeRoadAddress, homeAddressKey, homeLocation);
	}

	/** 아직 입력하지 않았으면 null */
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
