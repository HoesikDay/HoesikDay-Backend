package com.hoesikday.backend.restaurant.repository;

import com.hoesikday.backend.restaurant.entity.RestaurantSyncRun;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantSyncRunRepository extends JpaRepository<RestaurantSyncRun, Long> {
}
