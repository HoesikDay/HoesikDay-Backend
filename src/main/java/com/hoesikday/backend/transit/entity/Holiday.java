package com.hoesikday.backend.transit.entity;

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

/**
 * 공휴일
 * <p>
 * 날짜 자체가 PK인 자연키 테이블. 막차의 요일 구분({@link DayType#HOLIDAY}) 판단에 사용한다.
 */
@Getter
@Entity
@Table(name = "holidays")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Holiday {

	/** 날짜 */
	@Id
	@Column(name = "date")
	private LocalDate date;

	/** 공휴일 이름 */
	@Column(name = "name", length = 50, nullable = false)
	private String name;

	@Builder
	private Holiday(LocalDate date, String name) {
		this.date = requireNonNull(date, "date는 필수입니다.");
		this.name = requireNonNull(name, "name은 필수입니다.");
	}
}
