package com.hoesikday.backend.route.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class RouteException extends BusinessException {

	public RouteException(RouteErrorCode errorCode) {
		super(errorCode);
	}
}
