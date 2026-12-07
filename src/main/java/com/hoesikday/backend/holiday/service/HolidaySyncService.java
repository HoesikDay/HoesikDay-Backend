package com.hoesikday.backend.holiday.service;

import com.hoesikday.backend.holiday.client.SpecialDay;
import com.hoesikday.backend.holiday.client.SpecialDayApiException;
import com.hoesikday.backend.holiday.client.SpecialDayClient;
import com.hoesikday.backend.holiday.entity.Holiday;
import com.hoesikday.backend.holiday.repository.HolidayRepository;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 특일정보 API로 한 해의 공휴일을 holidays 테이블에 맞춘다.
 * <p>
 * 열두 달을 <b>모두 받은 뒤에만</b> DB를 바꾼다. 중간에 한 달이라도 실패하면 아무것도 바꾸지 않고 기존 데이터를 그대로 둔다
 * (외부 API 장애로 공휴일이 사라지면 달력과 막차가 함께 틀린다).
 * API 호출은 트랜잭션 밖에서 하고, DB 반영만 짧은 트랜잭션으로 한다: 외부 API를 기다리는 동안 DB 연결을 붙잡지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HolidaySyncService {

	private final SpecialDayClient specialDayClient;
	private final HolidayRepository holidayRepository;
	private final TransactionTemplate transactionTemplate;

	/**
	 * 한 해의 공휴일을 받아 DB에 반영한다. 실패하면 기록만 남기고 기존 데이터를 유지한다.
	 *
	 * @return 반영했으면 true
	 */
	public boolean sync(int year) {
		if (!specialDayClient.hasServiceKey()) {
			log.warn("특일정보 API 인증키가 없어 {}년 공휴일 갱신을 건너뜁니다. .env의 DATA_GO_KR_SERVICE_KEY를 확인하세요.", year);
			return false;
		}
		List<SpecialDay> fetched = new ArrayList<>();
		try {
			for (Month month : Month.values()) {
				fetched.addAll(specialDayClient.getHolidays(year, month.getValue()));
			}
		} catch (SpecialDayApiException e) {
			log.warn("{}년 공휴일 갱신 실패, 기존 데이터를 유지합니다: {}", year, e.getMessage());
			return false;
		}
		Map<LocalDate, String> holidays = mergeSameDate(fetched);
		transactionTemplate.executeWithoutResult(status -> replaceYear(year, holidays));
		log.info("{}년 공휴일 {}일을 반영했습니다.", year, holidays.size());
		return true;
	}

	/** 같은 날 공휴일이 겹치면(예: 어린이날 + 부처님오신날) 이름을 합친다. 날짜가 PK라 한 행만 둘 수 있다 */
	static Map<LocalDate, String> mergeSameDate(List<SpecialDay> days) {
		// 이름을 처음 나온 순서대로, 중복 없이 모은 뒤 합친다 (같은 이름이 여러 번 와도 한 번만)
		Map<LocalDate, Set<String>> names = days.stream().collect(Collectors.groupingBy(SpecialDay::date,
			TreeMap::new, Collectors.mapping(SpecialDay::name, Collectors.toCollection(LinkedHashSet::new))));
		Map<LocalDate, String> merged = new TreeMap<>();
		names.forEach((date, dayNames) -> merged.put(date, String.join(", ", dayNames)));
		return merged;
	}

	/** 그 해의 holidays를 받은 목록과 같게 만든다: 새 날은 추가, 이름이 바뀐 날은 수정, 빠진 날(취소된 임시공휴일 등)은 삭제 */
	private void replaceYear(int year, Map<LocalDate, String> holidays) {
		Map<LocalDate, Holiday> existing = holidayRepository
			.findByDateBetweenOrderByDateAsc(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).stream()
			.collect(Collectors.toMap(Holiday::getDate, Function.identity()));

		holidays.forEach((date, name) -> {
			String trimmed = name.length() > Holiday.NAME_MAX_LENGTH ? name.substring(0, Holiday.NAME_MAX_LENGTH) : name;
			Holiday holiday = existing.remove(date);
			if (holiday == null) {
				holidayRepository.save(Holiday.builder().date(date).name(trimmed).build());
			} else if (!holiday.getName().equals(trimmed)) {
				holiday.changeName(trimmed);
			}
		});
		// 남은 것은 이번 응답에 없는 날
		holidayRepository.deleteAll(existing.values());
	}
}
