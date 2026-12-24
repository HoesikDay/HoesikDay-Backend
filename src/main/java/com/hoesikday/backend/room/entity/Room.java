package com.hoesikday.backend.room.entity;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.service.LocatedAddress;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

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

	/** 컬럼은 40자 */
	public static final int TITLE_MAX_LENGTH = 30;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 방장 */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "host_user_id", nullable = false)
	private User host;

	/** 확정 전에는 null */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "confirmed_date_option_id")
	private DateOption confirmedDateOption;

	/** 확정 전에는 null */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "confirmed_venue_id")
	private VenueCandidate confirmedVenue;

	@Column(name = "code", length = 12, nullable = false)
	private String code;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", length = 10, nullable = false)
	private RoomType type;

	@Column(name = "title", length = 40, nullable = false)
	private String title;

	@Column(name = "office_road_address", length = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH, nullable = false)
	private String officeRoadAddress;

	/** 주소 검색 결과의 addressKey. 예전 데이터는 null 가능 */
	@Column(name = "office_address_key", length = BuildingKey.MAX_LENGTH)
	private String officeAddressKey;

	/** WGS84, x = 경도, y = 위도. 예전 데이터는 null 가능 */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "office_location", columnDefinition = "geography(Point, 4326)")
	private Point officeLocation;

	@Column(name = "time_start")
	private LocalTime timeStart;

	@Enumerated(EnumType.STRING)
	@Column(name = "duration", length = 20, nullable = false)
	private RoomDuration duration;

	@Column(name = "budget_per_person")
	private Integer budgetPerPerson;

	/** 공식 회식 전용. 켜면 날짜 투표에서 애매해요·안 돼요 이름 숨김 (필수 멤버의 안 돼요는 표시) */
	@ColumnDefault("false")
	@Column(name = "anonymous", nullable = false)
	private boolean anonymous;

	/** 확정 전이면 null, 다시 확정하면 마지막 확정 일시 */
	@Column(name = "confirmed_at")
	private LocalDateTime confirmedAt;

	/**
	 * 시작 3시간 전 알림을 처리한 일시 (중복 발송 방지), 처리 전이면 null.
	 * 확정을 바꾸거나 취소하면 새 일정으로 다시 보내도록 초기화
	 */
	@Column(name = "reminded_at")
	private LocalDateTime remindedAt;

	/** soft delete */
	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	private Room(User host, String code, RoomType type, String title, String officeRoadAddress,
		String officeAddressKey, Point officeLocation, LocalTime timeStart, RoomDuration duration, Integer budgetPerPerson, Boolean anonymous) {
		this.host = requireNonNull(host, "host는 필수입니다.");
		this.code = requireNonNull(code, "code는 필수입니다.");
		this.type = requireNonNull(type, "type은 필수입니다.");
		this.title = requireNonNull(title, "title은 필수입니다.");
		this.officeRoadAddress = requireNonNull(officeRoadAddress, "officeRoadAddress는 필수입니다.");
		this.officeAddressKey = officeAddressKey;
		this.officeLocation = officeLocation;
		this.timeStart = timeStart;
		this.duration = requireNonNull(duration, "duration은 필수입니다.");
		this.budgetPerPerson = budgetPerPerson;
		this.anonymous = requireNonNullElse(anonymous, false);
	}

	public void changeTitle(String title) {
		this.title = requireNonNull(title, "title은 필수입니다.");
	}

	/** 초대 미리보기의 방장 회사만 변경, 이미 참여한 멤버의 회사는 유지 */
	public void changeOffice(LocatedAddress office) {
		this.officeRoadAddress = office.roadAddress();
		this.officeAddressKey = requireNonNull(office.addressKey(), "addressKey는 필수입니다.");
		this.officeLocation = requireNonNull(office.location(), "location은 필수입니다.");
	}

	public LocatedAddress office() {
		return LocatedAddress.stored(officeRoadAddress, officeAddressKey, officeLocation);
	}

	public void changeTimeStart(LocalTime timeStart) {
		this.timeStart = requireNonNull(timeStart, "timeStart는 필수입니다.");
	}

	public void changeDuration(RoomDuration duration) {
		this.duration = requireNonNull(duration, "duration은 필수입니다.");
	}

	/** null이면 삭제. 번개 회식은 항상 null */
	public void changeBudgetPerPerson(Integer budgetPerPerson) {
		this.budgetPerPerson = type == RoomType.OFFICIAL ? budgetPerPerson : null;
	}

	/** 번개 회식은 항상 false */
	public void changeAnonymous(boolean anonymous) {
		this.anonymous = type == RoomType.OFFICIAL && anonymous;
	}

	/** 이미 확정돼 있으면 새 날짜·장소로 변경. 진행 상태는 저장하지 않고 확정 날짜로 계산 (RoomProgress) */
	public void confirm(DateOption dateOption, VenueCandidate venue, LocalDateTime now) {
		this.confirmedDateOption = requireNonNull(dateOption, "dateOption은 필수입니다.");
		this.confirmedVenue = requireNonNull(venue, "venue는 필수입니다.");
		this.confirmedAt = requireNonNull(now, "now는 필수입니다.");
		// 바뀐 일정으로 리마인드를 다시 보내기 위한 초기화
		this.remindedAt = null;
	}

	public void cancelConfirmation() {
		this.confirmedDateOption = null;
		this.confirmedVenue = null;
		this.confirmedAt = null;
		this.remindedAt = null;
	}

	/** 보낸 경우와, 늦게 확정돼 보내지 않기로 한 경우 모두 기록 */
	public void markReminded(LocalDateTime now) {
		this.remindedAt = requireNonNull(now, "now는 필수입니다.");
	}

	/** 확정 전이면 null */
	public LocalDateTime confirmedStartAt() {
		LocalDate date = confirmedDate();
		return date == null || timeStart == null ? null : date.atTime(timeStart);
	}

	/** 시작 + 소요 시간 (자정을 넘기면 다음 날). 확정 전이거나 시작 시간이 없으면 null */
	public LocalDateTime confirmedEndAt() {
		LocalDateTime start = confirmedStartAt();
		return start == null ? null : start.plusMinutes(duration.getMinutes());
	}

	/** 한쪽만 남은 데이터도 확정으로 보고 잠금 */
	public boolean isConfirmed() {
		return confirmedDateOption != null || confirmedVenue != null;
	}

	/** 시작 + 소요 시간 (2차까지는 4시간), 시작 시간이 없으면 null */
	public LocalTime endTime() {
		return timeStart == null ? null : timeStart.plusMinutes(duration.getMinutes());
	}

	/** 확정 전이면 null */
	public LocalDate confirmedDate() {
		return confirmedDateOption == null ? null : confirmedDateOption.getDate();
	}

	/** 확정 전이면 null (프록시 초기화 없음) */
	public Long confirmedDateOptionId() {
		return confirmedDateOption == null ? null : confirmedDateOption.getId();
	}

	/** 확정 전이면 null (프록시 초기화 없음) */
	public Long confirmedVenueCandidateId() {
		return confirmedVenue == null ? null : confirmedVenue.getId();
	}

	/** 확정 전이면 null */
	public String confirmedPlaceName() {
		return confirmedVenue == null ? null : confirmedVenue.getName();
	}

	public void delete() {
		this.deletedAt = LocalDateTime.now();
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}
}
