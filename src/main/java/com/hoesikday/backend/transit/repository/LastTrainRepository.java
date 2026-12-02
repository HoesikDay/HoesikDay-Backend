package com.hoesikday.backend.transit.repository;

import com.hoesikday.backend.transit.entity.LastTrain;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LastTrainRepository extends JpaRepository<LastTrain, Long> {
}
