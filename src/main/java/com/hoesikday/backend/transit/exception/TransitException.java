package com.hoesikday.backend.transit.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class TransitException extends BusinessException {

	public TransitException(TransitErrorCode errorCode) {
		super(errorCode);
	}
}
