package com.hoesikday.backend.user.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class UserException extends BusinessException {

	public UserException(UserErrorCode errorCode) {
		super(errorCode);
	}
}
