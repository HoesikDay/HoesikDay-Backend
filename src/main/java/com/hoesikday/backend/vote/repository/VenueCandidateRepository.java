package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.vote.entity.VenueCandidate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VenueCandidateRepository extends JpaRepository<VenueCandidate, Long> {
}
