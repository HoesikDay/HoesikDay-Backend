package com.hoesikday.backend.room.entity;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.hoesikday.backend.global.entity.BaseTimeEntity;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.vote.entity.DateOption;
import com.hoesikday.backend.vote.entity.VenueCandidate;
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
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.SQLRestriction;

/**
 * 회식
 */
@Getter
@Entity
@Table(
	name = "rooms",
	uniqueConstraints = @UniqueConstraint(name = "uk_rooms_code", columnNames = "code"),
	indexes = {
		@Index(name = "idx_rooms_host_user_id", columnList = "host_user_id"),
		@Index(name = "idx_rooms_confirmed_date_option_id", columnList = "confirmed_date_option_id"),
		@Index(name = "idx_rooms_confirmed_venue_id", columnList = "confirmed_venue_id")
	}
)
@SQLRestriction("deleted_at IS NULL")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Room extends BaseTimeEntity {

	/** 회식 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 방을 만든 사용자 (FK: host_user_id → users) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "host_user_id", nullable = false)
	private User host;

	/** 확정된 날짜 후보 (FK: confirmed_date_option_id, 확정 전에는 null) */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "confirmed_date_option_id")
	private DateOption confirmedDateOption;

	/** 확정된 장소 후보 (FK: confirmed_venue_id → venue_candidates, 확정 전에는 null) */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "confirmed_venue_id")
	private VenueCandidate confirmedVenue;

	/** 초대 코드 */
	@Column(name = "code", length = 12, nullable = false)
	private String code;

	/** 회식 유형 (공식/번개) */
	@Enumerated(EnumType.STRING)
	@Column(name = "type", length = 10, nullable = false)
	private RoomType type;

	/** 회식 이름 */
	@Column(name = "title", length = 40, nullable = false)
	private String title;

	/** 상태 (투표중/진행중/완료) */
	@Enumerated(EnumType.STRING)
	@ColumnDefault("'VOTING'")
	@Column(name = "status", length = 10, nullable = false)
	private RoomStatus status;

	/** 회사 도로명 주소 */
	@Column(name = "office_road_address", length = 200, nullable = false)
	private String officeRoadAddress;

	/** 회사 좌표 (위도, 경도) */
	@Column(name = "office_location", length = 100, nullable = false)
	private String officeLocation;

	/** 회식 시작 시간 */
	@Column(name = "time_start")
	private LocalTime timeStart;

	/** 회식 종료 시간 */
	@Column(name = "time_end")
	private LocalTime timeEnd;

	/** 1인당 예산 */
	@Column(name = "budget_per_person")
	private Integer budgetPerPerson;

	/** 익명 여부 */
	@ColumnDefault("false")
	@Column(name = "anonymous", nullable = false)
	private boolean anonymous;

	/** 확정 일시 */
	@Column(name = "confirmed_at")
	private LocalDateTime confirmedAt;

	/** 삭제 일시 (soft delete) */
	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	private Room(User host, String code, RoomType type, String title, String officeRoadAddress,
		String officeLocation, LocalTime timeStart, LocalTime timeEnd, Integer budgetPerPerson, Boolean anonymous) {
		this.host = requireNonNull(host, "host는 필수입니다.");
		this.code = requireNonNull(code, "code는 필수입니다.");
		this.type = requireNonNull(type, "type은 필수입니다.");
		this.title = requireNonNull(title, "title은 필수입니다.");
		this.officeRoadAddress = requireNonNull(officeRoadAddress, "officeRoadAddress는 필수입니다.");
		this.officeLocation = requireNonNull(officeLocation, "officeLocation은 필수입니다.");
		this.timeStart = timeStart;
		this.timeEnd = timeEnd;
		this.budgetPerPerson = budgetPerPerson;
		this.anonymous = requireNonNullElse(anonymous, false);
		this.status = RoomStatus.VOTING;
	}

	public void delete() {
		this.deletedAt = LocalDateTime.now();
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}
}
