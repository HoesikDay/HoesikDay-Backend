package com.hoesikday.backend.holiday.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.transit.entity.DayType;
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
 * 공휴일 (한국천문연구원 특일정보로 채운다)
 * <p>
 * 날짜 자체가 PK인 자연키 테이블. 날짜 후보를 고르는 달력의 공휴일 표시와
 * 막차의 요일 구분({@link DayType#HOLIDAY}) 판단에 함께 쓴다.
 * 같은 날 공휴일이 두 개면(예: 어린이날과 부처님오신날) 이름을 쉼표로 합쳐 한 행에 둔다.
 */
@Getter
@Entity
@Table(name = "holidays")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Holiday {

	public static final int NAME_MAX_LENGTH = 50;

	/** 날짜 */
	@Id
	@Column(name = "date")
	private LocalDate date;

	/** 공휴일 이름 */
	@Column(name = "name", length = NAME_MAX_LENGTH, nullable = false)
	private String name;

	@Builder
	private Holiday(LocalDate date, String name) {
		this.date = requireNonNull(date, "date는 필수입니다.");
		this.name = requireNonNull(name, "name은 필수입니다.");
	}

	/** 특일정보에서 이름이 바뀌었을 때 (예: 공휴일이 하나 더 겹쳐 이름이 합쳐짐) */
	public void changeName(String name) {
		this.name = requireNonNull(name, "name은 필수입니다.");
	}
}
