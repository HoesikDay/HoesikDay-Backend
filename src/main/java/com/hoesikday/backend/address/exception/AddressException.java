package com.hoesikday.backend.address.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class AddressException extends BusinessException {

	public AddressException(AddressErrorCode errorCode) {
		super(errorCode);
	}
}
