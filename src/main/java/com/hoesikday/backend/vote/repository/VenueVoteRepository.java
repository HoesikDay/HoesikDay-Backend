package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.vote.entity.VenueVote;
import com.hoesikday.backend.vote.entity.VenueVoteId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VenueVoteRepository extends JpaRepository<VenueVote, VenueVoteId> {
}
