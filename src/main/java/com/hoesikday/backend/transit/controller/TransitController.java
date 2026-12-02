package com.hoesikday.backend.transit.controller;

import com.hoesikday.backend.transit.service.TransitService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/transits")
public class TransitController {

	private final TransitService transitService;
}
