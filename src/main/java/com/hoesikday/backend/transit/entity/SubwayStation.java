package com.hoesikday.backend.transit.entity;

import static java.util.Objects.requireNonNull;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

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

	/** 역 이름 (괄호 부제와 끝의 "역"을 뗀 기본 이름, 예: "강남") */
	@Column(name = "name", length = 50, nullable = false)
	private String name;

	/** 호선 */
	@Column(name = "line", length = 20, nullable = false)
	private String line;

	/** 지역 (이름이 같은 다른 역 구분용) */
	@Enumerated(EnumType.STRING)
	@Column(name = "region", length = 10, nullable = false)
	private StationRegion region;

	/** 역 좌표 (WGS84, x = 경도, y = 위도) */
	@JdbcTypeCode(SqlTypes.GEOGRAPHY)
	@Column(name = "location", columnDefinition = "geography(Point, 4326)", nullable = false)
	private Point location;

	/** 역 ID (외부 데이터 출처의 역 코드, 참고용이라 비어 있을 수 있음) */
	@Column(name = "source_code", length = 20)
	private String sourceCode;

	@Builder
	private SubwayStation(String name, String line, StationRegion region, Point location, String sourceCode) {
		this.name = requireNonNull(name, "name은 필수입니다.");
		this.line = requireNonNull(line, "line은 필수입니다.");
		this.region = requireNonNull(region, "region은 필수입니다.");
		this.location = requireNonNull(location, "location은 필수입니다.");
		this.sourceCode = sourceCode;
	}
}
