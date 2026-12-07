package com.hoesikday.backend.vote.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.restaurant.entity.Restaurant;
import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.transit.entity.SubwayStation;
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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.NotFound;
import org.hibernate.annotations.NotFoundAction;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 장소 후보
 * <p>
 * 두 가지로 올린다.
 * <ul>
 *   <li>검색으로 고른 가게: restaurant가 있고, 이름·종류는 올릴 때의 음식점 값을 복사하고, 가까운 역은 올릴 때 계산한다</li>
 *   <li>직접 입력: restaurant가 null이고, 이름·가까운 역·종류를 사용자가 입력한다</li>
 * </ul>
 * 이름·종류를 복사해 두는 이유: 음식점이 다음 적재 때 폐업 처리되면 restaurant를 읽을 수 없게 되는데(아래 설명),
 * 그래도 후보 목록에는 이름이 나와야 한다.
 * <p>
 * 같은 회식에 같은 음식점은 한 번만 올릴 수 있다 (schema.sql의 부분 유니크 인덱스, 삭제한 후보 제외).
 */
@Getter
@Entity
@Table(
	name = "venue_candidates",
	indexes = {
		@Index(name = "idx_venue_candidates_room_id", columnList = "room_id"),
		@Index(name = "idx_venue_candidates_restaurant_id", columnList = "restaurant_id"),
		@Index(name = "idx_venue_candidates_added_by", columnList = "added_by")
	}
)
@SQLRestriction("deleted_at IS NULL")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VenueCandidate {

	/** 가게 이름 최대 길이 (직접 입력). 음식점 이름을 복사할 때는 음식점 컬럼과 같은 200자까지 들어간다 */
	public static final int MANUAL_NAME_MAX_LENGTH = 50;

	public static final int MAP_URL_MAX_LENGTH = 500;

	/** 장소 후보 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 회식 (FK: room_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private Room room;

	/**
	 * 음식점 (FK: restaurant_id, 직접 입력한 장소거나 폐업 처리된 음식점이면 null)
	 * <p>
	 * Restaurant의 @SQLRestriction("closed_at IS NULL") 때문에 폐업 음식점은 FK 값이 있어도 행을 찾지 못한다.
	 * @NotFound(IGNORE)가 없으면 지연 로딩 때 EntityNotFoundException이 나므로 null로 처리한다.
	 * Hibernate는 @NotFound 연관을 지연 로딩할 수 없어(행이 있는지 알아야 null 여부를 정할 수 있음) EAGER로 둔다.
	 */
	@ManyToOne(fetch = FetchType.EAGER)
	@NotFound(action = NotFoundAction.IGNORE)
	@JoinColumn(name = "restaurant_id")
	private Restaurant restaurant;

	/** 추가한 참여자 (FK: added_by → room_members) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "added_by", nullable = false)
	private RoomMember addedBy;

	/** 가게 이름 (검색으로 고른 가게는 올릴 때의 음식점 이름) */
	@Column(name = "name", length = 200, nullable = false)
	private String name;

	/** 종류 (음식점과 같은 8개) */
	@Enumerated(EnumType.STRING)
	@Column(name = "category", length = 20, nullable = false)
	private RestaurantCategory category;

	/**
	 * 가까운 역 (FK: station_id, 같은 이름·지역 묶음의 대표 역).
	 * 직접 입력은 사용자가 고른 역이고, 검색으로 고른 가게는 올릴 때 계산한 역이다 (근처에 역이 없으면 null)
	 */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "station_id")
	private SubwayStation station;

	/** 1인 예상 금액 (원). 모르면 null (공공데이터에는 가격이 없다) */
	@Column(name = "price_per_person")
	private Integer pricePerPerson;

	/** 지도 링크 (선택) */
	@Column(name = "map_url", length = MAP_URL_MAX_LENGTH)
	private String mapUrl;

	/** 생성 일시 */
	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	/** 삭제 일시 (soft delete) */
	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	private VenueCandidate(Room room, RoomMember addedBy, Restaurant restaurant, String name,
		RestaurantCategory category, SubwayStation station, Integer pricePerPerson, String mapUrl) {
		this.room = requireNonNull(room, "room은 필수입니다.");
		this.addedBy = requireNonNull(addedBy, "addedBy는 필수입니다.");
		this.restaurant = restaurant;
		this.name = requireNonNull(name, "name은 필수입니다.");
		this.category = requireNonNull(category, "category는 필수입니다.");
		this.station = station;
		this.pricePerPerson = pricePerPerson;
		this.mapUrl = mapUrl;
	}

	public void delete() {
		this.deletedAt = LocalDateTime.now();
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}
}
