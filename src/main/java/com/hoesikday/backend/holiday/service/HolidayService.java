package com.hoesikday.backend.holiday.service;

import com.hoesikday.backend.holiday.dto.HolidayResponse;
import com.hoesikday.backend.holiday.exception.HolidayErrorCode;
import com.hoesikday.backend.holiday.exception.HolidayException;
import com.hoesikday.backend.holiday.repository.HolidayRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 요청마다 외부 API를 호출하지 않고 DB에 저장된 공휴일만 조회 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HolidayService {

	/** 한 번에 조회할 수 있는 최대 기간 (윤년 1년) */
	static final long MAX_DAYS = 366;

	private final HolidayRepository holidayRepository;

	/** 시작과 끝 날짜 포함, 날짜순 */
	public List<HolidayResponse> getHolidays(LocalDate from, LocalDate to) {
		if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
			throw new HolidayException(HolidayErrorCode.INVALID_RANGE);
		}
		return holidayRepository.findByDateBetweenOrderByDateAsc(from, to).stream()
			.map(HolidayResponse::of)
			.toList();
	}
}
