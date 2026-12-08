package com.hoesikday.backend.transit.service;

import com.hoesikday.backend.transit.repository.SubwayEdgeRepository;
import com.hoesikday.backend.transit.repository.SubwayStationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TransitService {

	private final SubwayStationRepository subwayStationRepository;
	private final SubwayEdgeRepository subwayEdgeRepository;
}
