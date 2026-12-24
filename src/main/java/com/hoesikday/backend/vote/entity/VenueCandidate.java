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
 * 검색한 가게는 restaurant가 있고, 직접 입력은 restaurant가 null.
 * 음식점이 폐업 처리되면 restaurant를 읽을 수 없어, 올릴 때 이름·종류를 복사해 저장.
 * 같은 회식의 중복 음식점은 schema.sql의 부분 유니크 인덱스로 방지 (삭제한 후보 제외)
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

	/** 직접 입력용. 음식점 이름을 복사할 때는 음식점 컬럼과 같은 200자까지 저장 */
	public static final int MANUAL_NAME_MAX_LENGTH = 50;

	public static final int MAP_URL_MAX_LENGTH = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private Room room;

	/**
	 * 직접 입력한 장소거나 폐업 처리된 음식점이면 null.
	 * 폐업 음식점은 @SQLRestriction 때문에 조회되지 않아, 예외 대신 null이 되도록 @NotFound(IGNORE) 사용.
	 * Hibernate는 @NotFound 연관을 지연 로딩할 수 없어 EAGER로 설정
	 */
	@ManyToOne(fetch = FetchType.EAGER)
	@NotFound(action = NotFoundAction.IGNORE)
	@JoinColumn(name = "restaurant_id")
	private Restaurant restaurant;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "added_by", nullable = false)
	private RoomMember addedBy;

	/** 검색한 가게는 올릴 때의 음식점 이름 */
	@Column(name = "name", length = 200, nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", length = 20, nullable = false)
	private RestaurantCategory category;

	/** 같은 이름·지역 묶음의 대표 역. 직접 입력은 사용자가 고른 역, 검색한 가게는 올릴 때 계산한 역 (근처에 없으면 null) */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "station_id")
	private SubwayStation station;

	/** 원 단위, 모르면 null */
	@Column(name = "price_per_person")
	private Integer pricePerPerson;

	@Column(name = "map_url", length = MAP_URL_MAX_LENGTH)
	private String mapUrl;

	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	/** soft delete */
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
