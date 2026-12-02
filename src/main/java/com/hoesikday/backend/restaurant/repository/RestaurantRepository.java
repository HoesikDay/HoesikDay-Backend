package com.hoesikday.backend.restaurant.repository;

import com.hoesikday.backend.restaurant.entity.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {
}
