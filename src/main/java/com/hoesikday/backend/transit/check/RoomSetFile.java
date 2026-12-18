package com.hoesikday.backend.transit.check;

import com.hoesikday.backend.transit.check.CheckPoint.Role;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 가상 회식방 파일 읽기·쓰기. 한 줄에 지점 하나: {@code room,role,name,latitude,longitude}.
 * 이름의 쉼표·줄바꿈은 쓸 때 공백으로 바꾼다 (따옴표 처리 없이 쉼표로 나눌 수 있게).
 */
final class RoomSetFile {

	static final String HEADER = "room,role,name,latitude,longitude";

	private RoomSetFile() {
	}

	static List<CheckPoint> read(Path file) {
		List<String> lines;
		try {
			lines = Files.readAllLines(file, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("방 파일을 읽지 못했습니다: " + file, e);
		}
		List<CheckPoint> points = new ArrayList<>();
		for (String line : lines) {
			if (line.isBlank() || line.equals(HEADER) || line.startsWith("#")) {
				continue;
			}
			String[] fields = line.split(",", -1);
			if (fields.length != 5) {
				throw new IllegalArgumentException("방 파일 형식이 다릅니다: " + line);
			}
			points.add(new CheckPoint(Integer.parseInt(fields[0].trim()), Role.valueOf(fields[1].trim()),
				fields[2].trim(), Double.parseDouble(fields[3].trim()), Double.parseDouble(fields[4].trim())));
		}
		return points;
	}

	static void write(Path file, List<CheckPoint> points) {
		List<String> lines = new ArrayList<>();
		lines.add(HEADER);
		for (CheckPoint point : points) {
			lines.add(String.format(Locale.ROOT, "%d,%s,%s,%.7f,%.7f", point.room(), point.role(),
				sanitize(point.name()), point.latitude(), point.longitude()));
		}
		try {
			Path parent = file.toAbsolutePath().getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.write(file, lines, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("방 파일을 쓰지 못했습니다: " + file, e);
		}
	}

	static String sanitize(String name) {
		return name.replaceAll("[,\\r\\n]+", " ").trim();
	}
}
