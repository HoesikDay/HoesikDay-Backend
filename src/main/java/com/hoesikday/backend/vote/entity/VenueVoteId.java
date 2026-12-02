package com.hoesikday.backend.vote.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 장소 투표 복합키 (room_member_id, venue_candidate_id)
 * <p>
 * Hibernate는 복합키 컬럼을 필드 이름 알파벳순으로 배치한다. 필드 이름을 바꾸면 PK 컬럼 순서도 바뀔 수 있다.
 */
@Getter
@Embeddable
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class VenueVoteId implements Serializable {

	private Long venueCandidateId;

	private Long roomMemberId;
}
