package com.hoesikday.backend.user.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.TestcontainersConfiguration;
import jakarta.persistence.EntityManager;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** User를 실제 DB(PostgreSQL)에 저장하고 다시 읽어 기본값과 못 먹는 음식 저장 형식을 확인한다. */
@SpringBootTest
@Transactional
@Import(TestcontainersConfiguration.class)
class UserPersistenceTest {

	@Autowired
	private EntityManager em;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void 새_사용자는_마셔요_근처역_유형_빈_음식_목록이다() {
		Long id = save(User.builder().name("홍길동").build());

		User found = em.find(User.class, id);
		assertThat(found.isDrinks()).isTrue();
		assertThat(found.getHomeType()).isEqualTo(HomeType.STA);
		assertThat(found.getDietTags()).isEmpty();
		assertThat(found.getHomeStation()).isNull();
		assertThat(dietTagsColumn(id)).isEmpty();
	}

	@Test
	void 내_정보를_바꾸면_save_없이도_저장된다() {
		Long id = save(User.builder().name("홍길동").build());
		User user = em.find(User.class, id);

		user.updateProfile("김철수", null, Set.of(DietTag.PORK, DietTag.SEAFOOD), "오이", false);
		em.flush();
		em.clear();

		User found = em.find(User.class, id);
		assertThat(found.getName()).isEqualTo("김철수");
		assertThat(found.getDietTags()).containsExactly(DietTag.SEAFOOD, DietTag.PORK);
		assertThat(found.getDietNote()).isEqualTo("오이");
		assertThat(found.isDrinks()).isFalse();
		assertThat(dietTagsColumn(id)).isEqualTo("SEAFOOD,PORK");
	}

	@Test
	void 못_먹는_음식을_비우면_빈_문자열로_저장된다() {
		Long id = save(User.builder().name("홍길동").build());
		em.find(User.class, id).updateProfile("홍길동", null, Set.of(DietTag.VEGAN), null, true);
		em.flush();

		em.find(User.class, id).updateProfile("홍길동", null, Set.of(), null, true);
		em.flush();

		assertThat(dietTagsColumn(id)).isEmpty();
	}

	private Long save(User user) {
		em.persist(user);
		em.flush();
		em.clear();
		return user.getId();
	}

	private String dietTagsColumn(Long id) {
		return jdbcTemplate.queryForObject("SELECT diet_tags FROM users WHERE id = ?", String.class, id);
	}
}
