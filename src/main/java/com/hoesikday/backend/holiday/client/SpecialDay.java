package com.hoesikday.backend.holiday.client;

import java.time.LocalDate;

/** 특일정보 API의 공휴일 한 건 */
public record SpecialDay(LocalDate date, String name) {
}
