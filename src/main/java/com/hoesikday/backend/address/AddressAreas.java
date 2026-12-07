package com.hoesikday.backend.address;

import java.util.Map;

/**
 * 도로명 주소에서 화면에 짧게 보여줄 지역 이름("서울 강남구")을 만든다. 홈 목록·초대 미리보기의 "OO 출발"에 쓴다.
 * <p>
 * 동 이름을 따로 저장하지 않기로 해서, 저장된 도로명 주소(행안부 주소 검색의 roadAddr)를 잘라 만든다.
 * 시·도 다음 칸이 지역마다 달라서 규칙을 나눈다.
 * <ul>
 *   <li>특별시·광역시: 시·도 줄임 + 구/군 → "서울 강남구", "부산 기장군"</li>
 *   <li>도 + 구가 있는 시: 시 + 구 → "성남시 분당구" (시 이름만으로 어느 도인지 알 수 있고, 세 칸이면 길다)</li>
 *   <li>도 + 구가 없는 시·군: 시·도 줄임 + 시/군 → "경기 화성시", "경기 가평군"</li>
 *   <li>세종특별자치시: 아래에 구가 없다 → "세종시"</li>
 * </ul>
 * 규칙에 맞지 않는 주소는 앞의 두 칸을 그대로 쓴다. 화면 표시용이라 계산에는 쓰지 않는다.
 */
public final class AddressAreas {

	/** 행안부 주소의 시·도 이름 → 화면에 쓰는 짧은 이름 */
	private static final Map<String, String> SIDO_SHORT_NAMES = Map.ofEntries(
		Map.entry("서울특별시", "서울"),
		Map.entry("부산광역시", "부산"),
		Map.entry("대구광역시", "대구"),
		Map.entry("인천광역시", "인천"),
		Map.entry("광주광역시", "광주"),
		Map.entry("대전광역시", "대전"),
		Map.entry("울산광역시", "울산"),
		Map.entry("세종특별자치시", "세종"),
		Map.entry("경기도", "경기"),
		Map.entry("강원도", "강원"),
		Map.entry("강원특별자치도", "강원"),
		Map.entry("충청북도", "충북"),
		Map.entry("충청남도", "충남"),
		Map.entry("전라북도", "전북"),
		Map.entry("전북특별자치도", "전북"),
		Map.entry("전라남도", "전남"),
		Map.entry("경상북도", "경북"),
		Map.entry("경상남도", "경남"),
		Map.entry("제주특별자치도", "제주"));

	private AddressAreas() {
	}

	/**
	 * @param roadAddress 도로명 주소 (예: "서울특별시 강남구 테헤란로 152")
	 * @return 짧은 지역 이름 (예: "서울 강남구"). 주소가 null이거나 비어 있으면 null
	 */
	public static String of(String roadAddress) {
		if (roadAddress == null || roadAddress.isBlank()) {
			return null;
		}
		String[] parts = roadAddress.strip().split("\\s+");
		String sido = parts[0];
		String shortSido = SIDO_SHORT_NAMES.get(sido);
		if (shortSido == null) {
			return firstTwo(parts);
		}
		if (sido.equals("세종특별자치시")) {
			return "세종시";
		}
		if (parts.length < 2) {
			return shortSido;
		}
		String second = parts[1];
		boolean province = sido.endsWith("도");
		// 도 아래 구가 있는 시: "경기도 성남시 분당구 …" → "성남시 분당구"
		if (province && second.endsWith("시") && parts.length >= 3 && parts[2].endsWith("구")) {
			return second + " " + parts[2];
		}
		// 특별시·광역시의 구/군, 도의 시/군
		if (second.endsWith("구") || second.endsWith("군") || (province && second.endsWith("시"))) {
			return shortSido + " " + second;
		}
		return shortSido;
	}

	private static String firstTwo(String[] parts) {
		return parts.length >= 2 ? parts[0] + " " + parts[1] : parts[0];
	}
}
