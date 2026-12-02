package com.hoesikday.backend.vote.exception;

import com.hoesikday.backend.global.exception.BusinessException;

public class VoteException extends BusinessException {

	public VoteException(VoteErrorCode errorCode) {
		super(errorCode);
	}
}
