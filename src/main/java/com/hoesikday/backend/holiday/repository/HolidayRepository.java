package com.hoesikday.backend.holiday.repository;

import com.hoesikday.backend.holiday.entity.Holiday;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayRepository extends JpaRepository<Holiday, LocalDate> {

	/** 기간 안의 공휴일 (양 끝 포함), 날짜순. 날짜가 PK라 PK 인덱스로 범위를 찾는다 */
	List<Holiday> findByDateBetweenOrderByDateAsc(LocalDate from, LocalDate to);
}
