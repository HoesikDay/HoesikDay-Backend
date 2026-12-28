package com.hoesikday.backend;

import com.hoesikday.backend.support.FakeJusoCoordConfiguration;
import com.hoesikday.backend.support.FakeKakaoTaxiFareConfiguration;
import com.hoesikday.backend.support.FakeKakaoTransitConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * 테스트용 PostgreSQL(PostGIS), Redis, Kafka 컨테이너, 로컬 docker-compose와 같은 이미지와 초기화 스크립트 사용 (Docker 필요).
 * 모든 통합 테스트가 실제 API를 호출하지 않도록 행안부 좌표와 카카오 클라이언트도 가짜로 교체
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({FakeJusoCoordConfiguration.class, FakeKakaoTransitConfiguration.class,
	FakeKakaoTaxiFareConfiguration.class})
public class TestcontainersConfiguration {

	private static final DockerImageName POSTGIS = DockerImageName.parse("postgis/postgis:17-3.5")
		.asCompatibleSubstituteFor("postgres");

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgres() {
		// 이미지의 PostGIS 설치 스크립트(10_postgis.sh)는 유지하고, 프로젝트 초기화 스크립트 추가
		return new PostgreSQLContainer(POSTGIS)
			.withCopyFileToContainer(MountableFile.forHostPath("docker/db/init/01-extensions.sql"),
				"/docker-entrypoint-initdb.d/01-extensions.sql");
	}

	@Bean
	@ServiceConnection(name = "redis")
	GenericContainer<?> redis() {
		return new GenericContainer<>("redis:8.6-alpine").withExposedPorts(6379);
	}

	@Bean
	@ServiceConnection
	KafkaContainer kafka() {
		// 컨슈머를 켤 때마다 다른 컨슈머를 기다리는 시간(기본 3초) 제거
		return new KafkaContainer("apache/kafka:4.4.0").withEnv("KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS", "0");
	}
}
