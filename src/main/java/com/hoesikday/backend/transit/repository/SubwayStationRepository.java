package com.hoesikday.backend.transit.repository;

import com.hoesikday.backend.transit.entity.SubwayStation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubwayStationRepository extends JpaRepository<SubwayStation, Long> {
}
