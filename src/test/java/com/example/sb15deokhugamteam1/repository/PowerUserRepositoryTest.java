package com.example.sb15deokhugamteam1.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.PowerUser;
import com.example.sb15deokhugamteam1.entity.User;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresTestConfig.class)
@Transactional
class PowerUserRepositoryTest {

    @Autowired
    private EntityManager em;

    @Autowired
    private PowerUserRepository powerUserRepository;

    @Test
    @DisplayName("저장 시 BaseEntity의 UUID id와 Instant createdAt이 포함된 엔티티를 반환한다")
    void save_returnsSavedEntityWithIdAndCreatedAt() {
        // given
        UUID userId = UUID.randomUUID();
        PowerUser powerUser = createPowerUser(
                userId,
                "파워유저1",
                Period.DAILY,
                LocalDate.of(2026, 11, 24),
                1L,
                92.0
        );

        // when
        PowerUser saved = powerUserRepository.saveAndFlush(powerUser);

        // then
        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUserId()).isEqualTo(userId);
    }

    @Test
    @DisplayName("period, baseDate, userId로 단건 조회 및 존재 여부를 확인할 수 있다")
    void findAndExistsByUniqueKey_returnsExpectedResult() {
        // given
        LocalDate baseDate = LocalDate.of(2026, 11, 24);
        UUID userId = UUID.randomUUID();
        UUID missingUserId = UUID.randomUUID();
        PowerUser powerUser = createPowerUser(userId, "유저A", Period.DAILY, baseDate, 1L, 90.0);

        powerUserRepository.saveAndFlush(powerUser);

        // when
        Optional<PowerUser> found = powerUserRepository.findByPeriodAndBaseDateAndUserId(
                Period.DAILY, baseDate, userId
        );
        boolean exists = powerUserRepository.existsByPeriodAndBaseDateAndUserId(
                Period.DAILY, baseDate, userId
        );
        boolean notExists = powerUserRepository.existsByPeriodAndBaseDateAndUserId(
                Period.DAILY, baseDate, missingUserId
        );

        // then
        assertThat(found).isPresent();
        assertThat(found.get().getUserId()).isEqualTo(userId);
        assertThat(exists).isTrue();
        assertThat(notExists).isFalse();
    }

    @Test
    @DisplayName("커서 유무에 따라 rank 오름차순 페이지를 반환한다")
    void findRankingWithCursor_returnsExpectedPages() {
        // given
        LocalDate baseDate = LocalDate.of(2026, 11, 24);
        Pageable firstPageable = PageRequest.of(0, 1);
        Pageable secondPageable = PageRequest.of(0, 2);

        PowerUser user1 = createPowerUser(savedId(), "유저1", Period.WEEKLY, baseDate, 1L,
                95.0);
        PowerUser user2 = createPowerUser(savedId(), "유저2", Period.WEEKLY, baseDate, 2L,
                80.0);
        PowerUser user3 = createPowerUser(savedId(), "유저3", Period.WEEKLY, baseDate, 3L,
                70.0);

        powerUserRepository.saveAllAndFlush(List.of(user1, user2, user3));

        // when
        List<PowerUser> firstPage = powerUserRepository.findRankingWithCursorAsc(
                Period.WEEKLY, baseDate, null, firstPageable
        );
        List<PowerUser> secondPage = powerUserRepository.findRankingWithCursorAsc(
                Period.WEEKLY, baseDate, 1L, secondPageable
        );

        // then
        assertThat(firstPage).extracting(PowerUser::getRank).containsExactly(1L);
        assertThat(secondPage).extracting(PowerUser::getRank).containsExactly(2L, 3L);
    }

    @Test
    @DisplayName("유니크 키 중복 저장 시 DataIntegrityViolationException이 발생한다")
    void save_duplicateUniqueKey_throwsDataIntegrityViolationException() {
        // given
        LocalDate baseDate = LocalDate.of(2026, 11, 24);
        UUID userId = UUID.randomUUID();
        powerUserRepository.saveAndFlush(createPowerUser(
                userId, "유저1 중복", Period.DAILY, baseDate, 1L, 80.0
        ));
        PowerUser duplicate = createPowerUser(
                userId, "유저1 중복", Period.DAILY, baseDate, 2L, 80.0
        );

        // when & then
        assertThatThrownBy(() -> powerUserRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("특정 period와 baseDate의 데이터를 순위순 조회하고 일괄 삭제할 수 있다")
    void findAllAndDeleteByPeriodAndBaseDate_worksAsExpected() {
        // given
        LocalDate baseDate = LocalDate.of(2026, 11, 24);
        PowerUser user1 = createPowerUser(UUID.randomUUID(), "유저1", Period.MONTHLY, baseDate, 1L,
                90.0);
        PowerUser user2 = createPowerUser(UUID.randomUUID(), "유저2", Period.MONTHLY, baseDate, 2L,
                80.0);

        powerUserRepository.saveAllAndFlush(List.of(user1, user2));

        // when
        List<PowerUser> ordered = powerUserRepository.findAllByPeriodAndBaseDateOrderByRankAsc(
                Period.MONTHLY, baseDate
        );
        powerUserRepository.deleteAllByPeriodAndBaseDate(Period.MONTHLY, baseDate);

        // then
        assertThat(ordered).extracting(PowerUser::getRank).containsExactly(1L, 2L);
        assertThat(powerUserRepository.findAllByPeriodAndBaseDateOrderByRankAsc(
                Period.MONTHLY, baseDate))
                .isEmpty();
    }

    // 테스트용 PowerUser 생성 헬퍼 메서드
    private PowerUser createPowerUser(
            UUID userId,
            String nickname,
            Period period,
            LocalDate baseDate,
            Long rank,
            Double score
    ) {
        return PowerUser.builder()
                .userId(userId)
                .nickname(nickname)
                .period(period)
                .baseDate(baseDate)
                .rank(rank)
                .score(score)
                .reviewScoreSum(45.0)
                .likeCount(30L)
                .commentCount(10L)
                .build();
    }

    // 원본이 있어야 순위 조회에 나온다
    private UUID savedId() {
        User user = new User(
                UUID.randomUUID() + "@test.com", "유저", "$2a$10$" + "a".repeat(53));
        em.persist(user);
        return user.getId();
    }
}
