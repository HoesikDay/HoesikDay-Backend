package com.hoesikday.backend.room.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class RoomException extends BusinessException {

	public RoomException(RoomErrorCode errorCode) {
		super(errorCode);
	}
}
