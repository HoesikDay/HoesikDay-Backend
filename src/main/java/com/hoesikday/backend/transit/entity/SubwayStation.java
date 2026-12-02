package com.hoesikday.backend.transit.entity;

import static java.util.Objects.requireNonNull;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 지하철역
 */
@Getter
@Entity
@Table(
	name = "subway_stations",
	uniqueConstraints = @UniqueConstraint(
		name = "uk_subway_stations_name_line",
		columnNames = {"name", "line"}
	)
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SubwayStation {

	/** 지하철역 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 역 이름 */
	@Column(name = "name", length = 50, nullable = false)
	private String name;

	/** 호선 */
	@Column(name = "line", length = 20, nullable = false)
	private String line;

	/** 역 좌표 (위도, 경도) */
	@Column(name = "location", length = 100, nullable = false)
	private String location;

	/** 역 ID (외부 데이터 출처의 역 코드, 참고용이라 비어 있을 수 있음) */
	@Column(name = "source_code", length = 20)
	private String sourceCode;

	@Builder
	private SubwayStation(String name, String line, String location, String sourceCode) {
		this.name = requireNonNull(name, "name은 필수입니다.");
		this.line = requireNonNull(line, "line은 필수입니다.");
		this.location = requireNonNull(location, "location은 필수입니다.");
		this.sourceCode = sourceCode;
	}
}
