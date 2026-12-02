package com.hoesikday.backend.transit.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum TransitErrorCode implements ErrorCode {

	SUBWAY_STATION_NOT_FOUND(HttpStatus.NOT_FOUND, "TRANSIT_404_1", "지하철역을 찾을 수 없습니다."),
	LAST_TRAIN_NOT_FOUND(HttpStatus.NOT_FOUND, "TRANSIT_404_2", "막차 정보를 찾을 수 없습니다."),
	SUBWAY_EDGE_NOT_FOUND(HttpStatus.NOT_FOUND, "TRANSIT_404_3", "구간 정보를 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
