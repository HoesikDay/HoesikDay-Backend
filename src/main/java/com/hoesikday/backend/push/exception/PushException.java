package com.hoesikday.backend.push.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class PushException extends BusinessException {

	public PushException(PushErrorCode errorCode) {
		super(errorCode);
	}
}
