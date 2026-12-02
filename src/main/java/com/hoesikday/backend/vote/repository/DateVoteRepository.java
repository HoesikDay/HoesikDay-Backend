package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.vote.entity.DateVote;
import com.hoesikday.backend.vote.entity.DateVoteId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DateVoteRepository extends JpaRepository<DateVote, DateVoteId> {
}
