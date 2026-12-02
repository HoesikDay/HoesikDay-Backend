package com.hoesikday.backend.vote.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.restaurant.entity.Restaurant;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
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
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 장소 후보
 * <p>
 * 우리 DB의 음식점(restaurant)을 가리키거나, DB에 없는 곳이면 카카오 장소 정보만 가질 수 있다.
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

	/** 장소 후보 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 회식 (FK: room_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private Room room;

	/** 음식점 (FK: restaurant_id, DB에 없는 장소면 null) */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "restaurant_id")
	private Restaurant restaurant;

	/** 추가한 참여자 (FK: added_by → room_members) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "added_by", nullable = false)
	private RoomMember addedBy;

	/** 카카오 장소 ID */
	@Column(name = "kakao_place_id", length = 20)
	private String kakaoPlaceId;

	/** 카카오 장소 URL */
	@Column(name = "kakao_place_url", length = 200)
	private String kakaoPlaceUrl;

	/** 메모 */
	@Column(name = "memo", length = 100)
	private String memo;

	/** 생성 일시 */
	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	/** 삭제 일시 (soft delete) */
	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	private VenueCandidate(Room room, Restaurant restaurant, RoomMember addedBy, String kakaoPlaceId,
		String kakaoPlaceUrl, String memo) {
		this.room = requireNonNull(room, "room은 필수입니다.");
		this.addedBy = requireNonNull(addedBy, "addedBy는 필수입니다.");
		this.restaurant = restaurant;
		this.kakaoPlaceId = kakaoPlaceId;
		this.kakaoPlaceUrl = kakaoPlaceUrl;
		this.memo = memo;
	}

	public void delete() {
		this.deletedAt = LocalDateTime.now();
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}
}
