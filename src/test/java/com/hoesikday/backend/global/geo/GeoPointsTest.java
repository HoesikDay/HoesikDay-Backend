package com.hoesikday.backend.global.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Point;

class GeoPointsTest {

	@Test
	void 위도는_y_경도는_x이고_SRID는_4326이다() {
		Point point = GeoPoints.of(37.4979, 127.0276);

		assertThat(point.getY()).isEqualTo(37.4979);
		assertThat(point.getX()).isEqualTo(127.0276);
		assertThat(point.getSRID()).isEqualTo(4326);
		assertThat(GeoPoints.latitude(point)).isEqualTo(37.4979);
		assertThat(GeoPoints.longitude(point)).isEqualTo(127.0276);
	}

	@Test
	void 범위를_벗어나면_예외가_난다() {
		// 위도·경도를 바꿔 넣은 경우 (경도 127은 위도 범위를 넘는다)
		assertThatThrownBy(() -> GeoPoints.of(127.0276, 37.4979)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> GeoPoints.of(37.5, 181)).isInstanceOf(IllegalArgumentException.class);
	}
}
