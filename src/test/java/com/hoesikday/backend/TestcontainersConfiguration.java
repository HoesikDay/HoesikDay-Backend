package com.hoesikday.backend;

import com.hoesikday.backend.support.FakeJusoCoordConfiguration;
import com.hoesikday.backend.support.FakeKakaoTaxiFareConfiguration;
import com.hoesikday.backend.support.FakeKakaoTransitConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * 테스트용 PostgreSQL(PostGIS) 컨테이너
 * <p>
 * 로컬 docker-compose와 같은 이미지와 초기화 스크립트(postgis, pg_trgm 확장 설치)를 쓴다.
 * {@link ServiceConnection}이 컨테이너 접속 정보를 spring.datasource에 넣어 주므로, 테스트는 로컬 DB에 접속하지 않는다.
 * 테스트 실행에 Docker가 필요하다.
 * <p>
 * 행안부 좌표제공 API와 카카오 대중교통 경로 조회·카카오모빌리티 택시 요금도 가짜({@link FakeJusoCoordConfiguration},
 * {@link FakeKakaoTransitConfiguration}, {@link FakeKakaoTaxiFareConfiguration})로
 * 함께 바꾼다: 이 설정을 쓰는 모든 통합 테스트가 실제 API 없이 돈다.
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
		// 이미지에 들어 있는 PostGIS 설치 스크립트(10_postgis.sh)는 그대로 두고, 프로젝트 초기화 스크립트를 옆에 추가한다
		return new PostgreSQLContainer(POSTGIS)
			.withCopyFileToContainer(MountableFile.forHostPath("docker/db/init/01-extensions.sql"),
				"/docker-entrypoint-initdb.d/01-extensions.sql");
	}
}
