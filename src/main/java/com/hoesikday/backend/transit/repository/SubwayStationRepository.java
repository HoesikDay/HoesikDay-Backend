package com.hoesikday.backend.transit.repository;

import com.hoesikday.backend.transit.entity.SubwayStation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubwayStationRepository extends JpaRepository<SubwayStation, Long> {

	/**
	 * 이름에 keyword가 들어간 역 (name LIKE '%keyword%').
	 * Spring Data가 keyword 안의 %, _를 이스케이프하므로 사용자가 입력한 기호가 와일드카드로 동작하지 않는다.
	 */
	List<SubwayStation> findByNameContaining(String keyword);
}
