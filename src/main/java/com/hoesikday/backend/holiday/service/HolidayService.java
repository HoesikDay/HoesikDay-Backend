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

/** 공휴일 조회 (DB에 받아 둔 것만 본다. 사용자 요청마다 외부 API를 부르지 않는다) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HolidayService {

	/** 한 번에 조회할 수 있는 최대 기간 (윤년 1년) */
	static final long MAX_DAYS = 366;

	private final HolidayRepository holidayRepository;

	/**
	 * 기간 안의 공휴일 (양 끝 포함), 날짜순.
	 *
	 * @throws HolidayException from이 to보다 늦거나 기간이 366일을 넘으면 400
	 */
	public List<HolidayResponse> getHolidays(LocalDate from, LocalDate to) {
		if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
			throw new HolidayException(HolidayErrorCode.INVALID_RANGE);
		}
		return holidayRepository.findByDateBetweenOrderByDateAsc(from, to).stream()
			.map(HolidayResponse::of)
			.toList();
	}
}
