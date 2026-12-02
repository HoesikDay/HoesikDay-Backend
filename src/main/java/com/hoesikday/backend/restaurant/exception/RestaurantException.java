package com.hoesikday.backend.restaurant.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class RestaurantException extends BusinessException {

	public RestaurantException(RestaurantErrorCode errorCode) {
		super(errorCode);
	}
}
