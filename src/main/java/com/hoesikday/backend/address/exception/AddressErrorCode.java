package com.hoesikday.backend.address.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AddressErrorCode implements ErrorCode {

	/** 도로명 주소와 주소 식별값 중 하나만 왔다 (둘은 주소 검색 결과에서 함께 온다) */
	ADDRESS_INCOMPLETE(HttpStatus.BAD_REQUEST, "ADDRESS_400_1",
		"도로명 주소(roadAddress)와 주소 식별값(addressKey)을 함께 보내세요."),

	/** 주소 식별값(addressKey)이 없거나 형식이 틀렸다 (가까운 역 미리보기) */
	ADDRESS_KEY_INVALID(HttpStatus.BAD_REQUEST, "ADDRESS_400_3",
		"주소 식별값(addressKey)이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요."),

	/** 행안부에 그 건물의 좌표가 없다 */
	ADDRESS_NOT_LOCATABLE(HttpStatus.BAD_REQUEST, "ADDRESS_400_2",
		"주소의 위치를 찾을 수 없습니다. 주소를 다시 검색해서 골라 주세요."),

	/** 행안부 장애·시간 초과·승인키 문제. 자세한 원인은 서버 로그에 남긴다 */
	ADDRESS_SEARCH_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "ADDRESS_503",
		"주소 검색을 잠시 사용할 수 없습니다. 잠시 후 다시 시도해 주세요."),

	/** 좌표제공 API 장애·시간 초과·승인키 문제. 주소 저장이면 저장하지 않는다 */
	ADDRESS_LOCATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "ADDRESS_503_2",
		"주소 위치를 잠시 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
