package com.hoesikday.backend.holiday.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class HolidayException extends BusinessException {

	public HolidayException(HolidayErrorCode errorCode) {
		super(errorCode);
	}
}
