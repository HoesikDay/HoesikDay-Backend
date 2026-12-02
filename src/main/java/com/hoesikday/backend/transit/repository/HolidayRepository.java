package com.hoesikday.backend.transit.repository;

import com.hoesikday.backend.transit.entity.Holiday;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayRepository extends JpaRepository<Holiday, LocalDate> {
}
