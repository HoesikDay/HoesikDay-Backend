package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.vote.repository.DateOptionRepository;
import com.hoesikday.backend.vote.repository.DateVoteRepository;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import com.hoesikday.backend.vote.repository.VenueVoteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VoteService {

	private final DateOptionRepository dateOptionRepository;
	private final DateVoteRepository dateVoteRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final VenueVoteRepository venueVoteRepository;
}
