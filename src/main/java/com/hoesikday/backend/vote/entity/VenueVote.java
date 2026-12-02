package com.hoesikday.backend.vote.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.room.entity.RoomMember;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 장소 투표
 * <p>
 * PK = (장소 후보, 투표자). 행이 있으면 찬성, 없으면 미투표다. 투표 취소는 행 삭제로 처리한다.
 */
@Getter
@Entity
@Table(
	name = "venue_votes",
	// Hibernate는 복합키 컬럼을 필드 이름 알파벳순으로 배치하므로 PK는 (room_member_id, venue_candidate_id)가 된다.
	// 따라서 venue_candidate_id 단독 조회(후보별 득표 수)용 인덱스를 따로 둔다.
	indexes = @Index(name = "idx_venue_votes_venue_candidate_id", columnList = "venue_candidate_id")
)
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VenueVote implements Persistable<VenueVoteId> {

	@EmbeddedId
	private VenueVoteId id;

	/** 장소 후보 (PFK: venue_candidate_id) */
	@MapsId("venueCandidateId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "venue_candidate_id")
	private VenueCandidate venueCandidate;

	/** 투표자 (PFK: room_member_id → room_members) */
	@MapsId("roomMemberId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_member_id")
	private RoomMember roomMember;

	/** 응답 일시 */
	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@Builder
	private VenueVote(VenueCandidate venueCandidate, RoomMember roomMember) {
		this.venueCandidate = requireNonNull(venueCandidate, "venueCandidate는 필수입니다.");
		this.roomMember = requireNonNull(roomMember, "roomMember는 필수입니다.");
		this.id = new VenueVoteId(venueCandidate.getId(), roomMember.getId());
	}

	/**
	 * 복합키는 직접 할당하므로 id 존재 여부로 신규 여부를 판단할 수 없다.
	 * 저장 전에는 auditing 값이 비어 있다는 점을 이용한다.
	 */
	@Override
	public boolean isNew() {
		return createdAt == null;
	}
}
