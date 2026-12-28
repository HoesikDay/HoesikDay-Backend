package com.hoesikday.backend.holiday.entity;

import static java.util.Objects.requireNonNull;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 공휴일. 달력 표시와 막차의 요일 구분에 사용하며, 날짜가 PK라 같은 날 겹치면 이름을 쉼표로 합쳐 저장 */
@Getter
@Entity
@Table(name = "holidays")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Holiday {

	public static final int NAME_MAX_LENGTH = 50;

	@Id
	@Column(name = "date")
	private LocalDate date;

	@Column(name = "name", length = NAME_MAX_LENGTH, nullable = false)
	private String name;

	@Builder
	private Holiday(LocalDate date, String name) {
		this.date = requireNonNull(date, "date는 필수입니다.");
		this.name = requireNonNull(name, "name은 필수입니다.");
	}

	/** 공휴일이 하나 더 겹치는 등 특일정보에서 이름이 바뀐 경우 사용 */
	public void changeName(String name) {
		this.name = requireNonNull(name, "name은 필수입니다.");
	}
}
