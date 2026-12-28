package com.hoesikday.backend.room.entity;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.service.LocatedAddress;
import com.hoesikday.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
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
import java.util.Comparator;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 회식 참여 기록, 같은 사용자라도 회식마다 별도의 행 */
@Getter
@Entity
@Table(
	name = "room_members",
	// 한 사용자는 한 회식에 한 번만 참여. 선두 컬럼이 room_id라 room_id 인덱스를 겸함
	uniqueConstraints = @UniqueConstraint(
		name = "uk_room_members_room_id_user_id",
		columnNames = {"room_id", "user_id"}
	),
	indexes = @Index(name = "idx_room_members_user_id", columnList = "user_id")
)
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomMember {

	/** 멤버 목록 순서: 방장 먼저, 그다음 참여한 순서 (회식 상세·날짜 투표·장소 투표 공통) */
	public static final Comparator<RoomMember> DISPLAY_ORDER = Comparator
		.comparing((RoomMember member) -> !member.isHost())
		.thenComparing(RoomMember::getJoinedAt)
		.thenComparing(RoomMember::getId);

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private Room room;

	@Enumerated(EnumType.STRING)
	@Column(name = "role", length = 10, nullable = false)
	private MemberRole role;

	@ColumnDefault("false")
	@Column(name = "required", nullable = false)
	private boolean required;

	/** 이 회식에서 출발하는 회사, 회식마다 다를 수 있음 */
	@Column(name = "office_road_address", length = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH, nullable = false)
	private String officeRoadAddress;

	/** 주소 검색 결과의 addressKey. 예전 데이터는 null 가능 */
	@Column(name = "office_address_key", length = BuildingKey.MAX_LENGTH)
	private String officeAddressKey;

	/** WGS84, x = 경도, y = 위도. 예전 데이터는 null 가능 */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "office_location", columnDefinition = "geography(Point, 4326)")
	private Point officeLocation;

	/**
	 * 이 회식에서의 음주 여부, User.drinks는 미리 채우는 기본값.
	 * 기존 행은 ddl-auto가 컬럼을 추가할 때 기본값 true로 저장
	 */
	@ColumnDefault("true")
	@Column(name = "drinks", nullable = false)
	private boolean drinks;

	/**
	 * 갑자기 못 가게 되면 불참(NO)으로 변경, 날짜 투표(date_votes)와는 별개의 값.
	 * 예전 행의 null은 참석으로 처리
	 */
	@Enumerated(EnumType.STRING)
	@Column(name = "status", length = 10)
	private AttendanceStatus status;

	@CreatedDate
	@Column(name = "joined_at", nullable = false, updatable = false)
	private LocalDateTime joinedAt;

	/** 참여 중이면 null */
	@Column(name = "left_at")
	private LocalDateTime leftAt;

	@Builder
	private RoomMember(User user, Room room, MemberRole role, Boolean required, String officeRoadAddress,
		String officeAddressKey, Point officeLocation, Boolean drinks) {
		this.user = requireNonNull(user, "user는 필수입니다.");
		this.room = requireNonNull(room, "room은 필수입니다.");
		this.role = requireNonNull(role, "role은 필수입니다.");
		this.required = requireNonNullElse(required, false);
		this.officeRoadAddress = requireNonNull(officeRoadAddress, "officeRoadAddress는 필수입니다.");
		this.officeAddressKey = officeAddressKey;
		this.officeLocation = officeLocation;
		this.drinks = requireNonNull(drinks, "drinks는 필수입니다.");
		this.status = AttendanceStatus.YES;
	}

	/** 내 정보의 회사는 유지 */
	public void changeOffice(LocatedAddress office) {
		this.officeRoadAddress = office.roadAddress();
		this.officeAddressKey = requireNonNull(office.addressKey(), "addressKey는 필수입니다.");
		this.officeLocation = requireNonNull(office.location(), "location은 필수입니다.");
	}

	public LocatedAddress office() {
		return LocatedAddress.stored(officeRoadAddress, officeAddressKey, officeLocation);
	}

	/** 내 회사 좌표가 없으면(예전 데이터) 회식 회사 좌표 사용, 둘 다 없으면 null */
	public Point departureOfficeLocation() {
		return officeLocation != null ? officeLocation : room.getOfficeLocation();
	}

	public void changeRequired(boolean required) {
		this.required = required;
	}

	/** 내 정보의 음주 여부는 유지 */
	public void changeDrinks(boolean drinks) {
		this.drinks = drinks;
	}

	public void changeAttending(boolean attending) {
		this.status = attending ? AttendanceStatus.YES : AttendanceStatus.NO;
	}

	/** 불참(NO)만 false, 예전에 null로 저장된 행은 참석으로 처리 */
	public boolean isAttending() {
		return status != AttendanceStatus.NO;
	}

	/** 이미 나간 경우 최초 퇴장 시각 유지 */
	public void leave() {
		if (this.leftAt == null) {
			this.leftAt = LocalDateTime.now();
		}
	}

	/** (room_id, user_id) 유니크 제약 때문에 새 행 대신 기존 행 재사용. 참석 여부는 참석으로 초기화 */
	public void rejoin() {
		this.leftAt = null;
		this.status = AttendanceStatus.YES;
	}

	public boolean isLeft() {
		return leftAt != null;
	}

	public boolean isHost() {
		return role == MemberRole.HOST;
	}
}
