package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.vote.entity.DateOption;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DateOptionRepository extends JpaRepository<DateOption, Long> {
}
