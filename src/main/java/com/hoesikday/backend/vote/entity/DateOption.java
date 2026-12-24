package com.hoesikday.backend.vote.entity;

import static java.util.Objects.requireNonNull;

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
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** (room_id, date) 부분 유니크 인덱스는 soft delete 조건 때문에 JPA로 표현할 수 없어 schema.sql에 정의 */
@Getter
@Entity
@Table(
	name = "date_options",
	indexes = {
		@Index(name = "idx_date_options_room_id", columnList = "room_id"),
		@Index(name = "idx_date_options_added_by", columnList = "added_by")
	}
)
@SQLRestriction("deleted_at IS NULL")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DateOption {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private Room room;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "added_by", nullable = false)
	private RoomMember addedBy;

	@Column(name = "date", nullable = false)
	private LocalDate date;

	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	/** soft delete */
	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	private DateOption(Room room, RoomMember addedBy, LocalDate date) {
		this.room = requireNonNull(room, "room은 필수입니다.");
		this.addedBy = requireNonNull(addedBy, "addedBy는 필수입니다.");
		this.date = requireNonNull(date, "date는 필수입니다.");
	}

	public void delete() {
		this.deletedAt = LocalDateTime.now();
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}
}
