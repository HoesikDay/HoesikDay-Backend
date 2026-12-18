package com.hoesikday.backend.route.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum RouteErrorCode implements ErrorCode {

	HOME_REQUIRED(HttpStatus.BAD_REQUEST, "ROUTE_400_1", "집 정보가 없어 집에 가는 길을 찾을 수 없습니다."),
	LOCATION_UNKNOWN(HttpStatus.BAD_REQUEST, "ROUTE_400_2", "회사나 장소의 위치를 알 수 없어 가는 길을 찾을 수 없습니다."),
	NOT_CONFIRMED(HttpStatus.CONFLICT, "ROUTE_409", "장소가 확정되지 않았습니다."),
	ROOM_DONE(HttpStatus.CONFLICT, "ROUTE_409_2", "지난 회식이라 가는 길을 찾지 않습니다."),
	ROUTE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "ROUTE_503", "지금은 가는 길을 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
