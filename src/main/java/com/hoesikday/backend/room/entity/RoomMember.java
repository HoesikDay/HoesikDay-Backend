package com.hoesikday.backend.room.entity;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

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

/**
 * 회식 참여자
 * <p>
 * 사용자(User)가 회식(Room)에 참여한 기록. 같은 사용자라도 회식마다 별도의 행을 가진다.
 */
@Getter
@Entity
@Table(
	name = "room_members",
	// 한 사용자는 한 회식에 한 번만 참여한다. 이 유니크 인덱스의 선두 컬럼이 room_id라서 room_id 인덱스를 겸한다.
	uniqueConstraints = @UniqueConstraint(
		name = "uk_room_members_room_id_user_id",
		columnNames = {"room_id", "user_id"}
	),
	indexes = @Index(name = "idx_room_members_user_id", columnList = "user_id")
)
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomMember {

	/** 참여 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 참여한 사용자 (FK: user_id → users) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	/** 회식 (FK: room_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private Room room;

	/** 참여자 역할 */
	@Enumerated(EnumType.STRING)
	@Column(name = "role", length = 10, nullable = false)
	private MemberRole role;

	/** 필수 참여 여부 */
	@ColumnDefault("false")
	@Column(name = "required", nullable = false)
	private boolean required;

	/** 이 회식에서 출발하는 회사 주소 (회식마다 다를 수 있다) */
	@Column(name = "office_road_address", length = 200, nullable = false)
	private String officeRoadAddress;

	/** 회사 좌표 (WGS84, x = 경도, y = 위도). 좌표 조회 연동 전까지 null일 수 있다 */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "office_location", columnDefinition = "geography(Point, 4326)")
	private Point officeLocation;

	/**
	 * 이 회식에서 술을 마시는지 (회식마다 다를 수 있다). 참여할 때 고른 값이고, 내 정보의 음주 여부(User.drinks)는 미리 채우는 기본값일 뿐이다.
	 * 기존 행은 ddl-auto가 컬럼을 추가할 때 기본값 true로 채운다
	 */
	@ColumnDefault("true")
	@Column(name = "drinks", nullable = false)
	private boolean drinks;

	/** 회식 참여 여부 (아직 응답하지 않았으면 null) */
	@Enumerated(EnumType.STRING)
	@Column(name = "status", length = 10)
	private AttendanceStatus status;

	/** 참여 일시 */
	@CreatedDate
	@Column(name = "joined_at", nullable = false, updatable = false)
	private LocalDateTime joinedAt;

	/** 퇴장 일시 */
	@Column(name = "left_at")
	private LocalDateTime leftAt;

	@Builder
	private RoomMember(User user, Room room, MemberRole role, Boolean required, String officeRoadAddress,
		Point officeLocation, Boolean drinks) {
		this.user = requireNonNull(user, "user는 필수입니다.");
		this.room = requireNonNull(room, "room은 필수입니다.");
		this.role = requireNonNull(role, "role은 필수입니다.");
		this.required = requireNonNullElse(required, false);
		this.officeRoadAddress = requireNonNull(officeRoadAddress, "officeRoadAddress는 필수입니다.");
		this.officeLocation = officeLocation;
		this.drinks = requireNonNull(drinks, "drinks는 필수입니다.");
	}

	/**
	 * 이 회식에서 출발하는 회사를 바꾼다. 내 정보의 회사는 그대로다.
	 *
	 * @param location 회사 좌표. 좌표 조회 연동 전까지 null일 수 있다
	 */
	public void changeOffice(String roadAddress, Point location) {
		this.officeRoadAddress = requireNonNull(roadAddress, "roadAddress는 필수입니다.");
		this.officeLocation = location;
	}

	/** 필수 멤버로 지정하거나 해제한다 (방장이 공식 회식에서) */
	public void changeRequired(boolean required) {
		this.required = required;
	}

	/** 이 회식에서의 술 여부만 바꾼다. 내 정보의 음주 여부는 그대로다 */
	public void changeDrinks(boolean drinks) {
		this.drinks = drinks;
	}

	public void changeAttendance(AttendanceStatus status) {
		this.status = requireNonNull(status, "status는 필수입니다.");
	}

	/** 회식 참여 여부 선택을 취소해 "선택 안 함"(null) 상태로 되돌린다. */
	public void clearAttendance() {
		this.status = null;
	}

	public boolean hasRespondedAttendance() {
		return status != null;
	}

	/** 회식 방에서 나간다. 이미 나간 경우 최초 퇴장 시점을 유지한다. */
	public void leave() {
		if (this.leftAt == null) {
			this.leftAt = LocalDateTime.now();
		}
	}

	/**
	 * 나갔던 방에 다시 들어온다.
	 * (room_id, user_id) 유니크 제약 때문에 새 행을 만들지 않고 기존 행을 되살린다.
	 */
	public void rejoin() {
		this.leftAt = null;
	}

	public boolean isLeft() {
		return leftAt != null;
	}

	public boolean isHost() {
		return role == MemberRole.HOST;
	}
}
