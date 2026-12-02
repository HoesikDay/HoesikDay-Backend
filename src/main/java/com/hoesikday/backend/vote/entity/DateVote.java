package com.hoesikday.backend.vote.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.room.entity.RoomMember;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 날짜 투표
 * <p>
 * PK = (날짜 후보, 투표자). 한 참여자는 한 날짜 후보에 한 번만 응답할 수 있고, 응답은 변경 가능하다.
 */
@Getter
@Entity
@Table(
	name = "date_votes",
	// Hibernate는 복합키 컬럼을 필드 이름 알파벳순으로 배치하므로 PK는 (date_option_id, room_member_id)가 된다.
	// 따라서 room_member_id 단독 조회용 인덱스를 따로 둔다.
	indexes = @Index(name = "idx_date_votes_room_member_id", columnList = "room_member_id")
)
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DateVote implements Persistable<DateVoteId> {

	@EmbeddedId
	private DateVoteId id;

	/** 날짜 후보 (PFK: date_option_id) */
	@MapsId("dateOptionId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "date_option_id")
	private DateOption dateOption;

	/** 투표자 (PFK: room_member_id → room_members) */
	@MapsId("roomMemberId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_member_id")
	private RoomMember roomMember;

	/** 참석 가능 여부 */
	@Enumerated(EnumType.STRING)
	@Column(name = "answer", length = 5, nullable = false)
	private VoteAnswer answer;

	/** 응답 일시 (최초 응답 및 변경 시 자동 기록) */
	@LastModifiedDate
	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	@Builder
	private DateVote(DateOption dateOption, RoomMember roomMember, VoteAnswer answer) {
		this.dateOption = requireNonNull(dateOption, "dateOption은 필수입니다.");
		this.roomMember = requireNonNull(roomMember, "roomMember는 필수입니다.");
		this.answer = requireNonNull(answer, "answer는 필수입니다.");
		this.id = new DateVoteId(dateOption.getId(), roomMember.getId());
	}

	public void changeAnswer(VoteAnswer answer) {
		this.answer = requireNonNull(answer, "answer는 필수입니다.");
	}

	/**
	 * 복합키는 직접 할당하므로 id 존재 여부로 신규 여부를 판단할 수 없다.
	 * 저장 전에는 auditing 값이 비어 있다는 점을 이용한다.
	 */
	@Override
	public boolean isNew() {
		return updatedAt == null;
	}
}
