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

	/** 회식 이름 최대 길이 (시안 입력 칸과 같다. 컬럼은 40자) */
	public static final int TITLE_MAX_LENGTH = 30;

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

	/** 회사 도로명 주소 */
	@Column(name = "office_road_address", length = 200, nullable = false)
	private String officeRoadAddress;

	/** 회사 주소 식별값 (주소 검색 결과의 addressKey). 예전 데이터는 null */
	@Column(name = "office_address_key", length = BuildingKey.MAX_LENGTH)
	private String officeAddressKey;

	/** 회사 좌표 (WGS84, x = 경도, y = 위도). 예전 데이터는 주소만 있고 null일 수 있다 */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "office_location", columnDefinition = "geography(Point, 4326)")
	private Point officeLocation;

	/** 회식 시작 시간 */
	@Column(name = "time_start")
	private LocalTime timeStart;

	/** 예상 소요 시간 */
	@Enumerated(EnumType.STRING)
	@Column(name = "duration", length = 20, nullable = false)
	private RoomDuration duration;

	/** 1인당 예산 */
	@Column(name = "budget_per_person")
	private Integer budgetPerPerson;

	/**
	 * "안 돼요" 익명 (공식 회식만). 켜면 날짜 투표에서 애매해요·안 돼요를 누른 사람 이름을 숨긴다 (필수 멤버의 안 돼요는 보인다).
	 * 방장이 회식 설정에서 켜고 끈다. 기본 꺼짐
	 */
	@ColumnDefault("false")
	@Column(name = "anonymous", nullable = false)
	private boolean anonymous;

	/** 확정 일시 (확정 전이면 null, 다시 확정하면 마지막으로 확정한 일시) */
	@Column(name = "confirmed_at")
	private LocalDateTime confirmedAt;

	/**
	 * 시작 3시간 전 리마인드 알림을 보낸(또는 보내지 않기로 정한) 일시. 아직이면 null.
	 * 두 번 보내지 않기 위해 남기고, 확정을 바꾸거나 취소하면 지워 새 일정으로 다시 보낸다
	 */
	@Column(name = "reminded_at")
	private LocalDateTime remindedAt;

	/** 삭제 일시 (soft delete) */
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

	/**
	 * 회식 회사를 바꾼다 (초대 미리보기의 방장 회사, 처음 쓰는 사람의 기본값). 이미 참여한 멤버의 회사는 그대로다.
	 */
	public void changeOffice(LocatedAddress office) {
		this.officeRoadAddress = office.roadAddress();
		this.officeAddressKey = requireNonNull(office.addressKey(), "addressKey는 필수입니다.");
		this.officeLocation = requireNonNull(office.location(), "location은 필수입니다.");
	}

	/** 회식 회사 주소 */
	public LocatedAddress office() {
		return LocatedAddress.stored(officeRoadAddress, officeAddressKey, officeLocation);
	}

	public void changeTimeStart(LocalTime timeStart) {
		this.timeStart = requireNonNull(timeStart, "timeStart는 필수입니다.");
	}

	public void changeDuration(RoomDuration duration) {
		this.duration = requireNonNull(duration, "duration은 필수입니다.");
	}

	/** 1인 예산을 바꾸거나(null이면) 지운다. 번개 회식은 예산이 없으므로 항상 null로 둔다 */
	public void changeBudgetPerPerson(Integer budgetPerPerson) {
		this.budgetPerPerson = type == RoomType.OFFICIAL ? budgetPerPerson : null;
	}

	/** "안 돼요" 익명을 켜거나 끈다. 번개 회식은 익명이 없으므로 항상 false로 둔다 */
	public void changeAnonymous(boolean anonymous) {
		this.anonymous = type == RoomType.OFFICIAL && anonymous;
	}

	/**
	 * 날짜와 장소를 확정한다. 이미 확정돼 있으면 새 날짜·장소로 바꾼다.
	 * 진행 상태(진행 중·확정·완료)는 저장하지 않고 확정 날짜로 계산한다 ({@link RoomProgress}).
	 */
	public void confirm(DateOption dateOption, VenueCandidate venue, LocalDateTime now) {
		this.confirmedDateOption = requireNonNull(dateOption, "dateOption은 필수입니다.");
		this.confirmedVenue = requireNonNull(venue, "venue는 필수입니다.");
		this.confirmedAt = requireNonNull(now, "now는 필수입니다.");
		// 일정이 바뀌었을 수 있으니 리마인드를 새 일정으로 다시 보낸다
		this.remindedAt = null;
	}

	/** 확정을 취소한다 (다시 투표할 수 있게 된다) */
	public void cancelConfirmation() {
		this.confirmedDateOption = null;
		this.confirmedVenue = null;
		this.confirmedAt = null;
		this.remindedAt = null;
	}

	/** 시작 3시간 전 리마인드를 처리했다고 남긴다 (보냈거나, 늦게 확정돼 보내지 않기로 했거나) */
	public void markReminded(LocalDateTime now) {
		this.remindedAt = requireNonNull(now, "now는 필수입니다.");
	}

	/** 확정된 회식의 시작 일시 (확정 전이면 null) */
	public LocalDateTime confirmedStartAt() {
		LocalDate date = confirmedDate();
		return date == null || timeStart == null ? null : date.atTime(timeStart);
	}

	/** 확정된 회식이 끝나는 일시 = 시작 + 소요 시간 (자정을 넘기면 다음 날). 확정 전이거나 시작 시간이 없으면 null */
	public LocalDateTime confirmedEndAt() {
		LocalDateTime start = confirmedStartAt();
		return start == null ? null : start.plusMinutes(duration.getMinutes());
	}

	/** 날짜·장소가 확정됐는지. 확정은 둘을 함께 저장하지만, 한쪽만 남은 데이터도 확정으로 보고 잠근다 */
	public boolean isConfirmed() {
		return confirmedDateOption != null || confirmedVenue != null;
	}

	/** 끝나는 시간 = 시작 + 소요 시간 (2차까지는 4시간). 시작 시간이 없으면 null */
	public LocalTime endTime() {
		return timeStart == null ? null : timeStart.plusMinutes(duration.getMinutes());
	}

	/** 확정된 날짜. 확정 전이면 null */
	public LocalDate confirmedDate() {
		return confirmedDateOption == null ? null : confirmedDateOption.getDate();
	}

	/** 확정된 날짜 후보 ID. 확정 전이면 null (프록시를 초기화하지 않는다) */
	public Long confirmedDateOptionId() {
		return confirmedDateOption == null ? null : confirmedDateOption.getId();
	}

	/** 확정된 장소 후보 ID. 확정 전이면 null (프록시를 초기화하지 않는다) */
	public Long confirmedVenueCandidateId() {
		return confirmedVenue == null ? null : confirmedVenue.getId();
	}

	/** 확정된 장소 이름 (검색한 가게·직접 입력 모두 후보에 저장한 이름). 확정 전이면 null */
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
