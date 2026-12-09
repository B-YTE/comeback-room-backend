package com.comebackroom.domain.tag.service;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.tag.dto.TagWithDisplayName;
import com.comebackroom.domain.tag.repository.TagRepository;
import com.comebackroom.global.config.TimeZoneConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NON_TEST)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({TestcontainersConfiguration.class, TimeZoneConfig.class,
        TagNormalizer.class, TagService.class})
public class TagServiceTest {

    private static final Duration WAIT_LIMIT = Duration.ofSeconds(5);

    @Autowired
    private TagService tagService;
    @Autowired
    private TagRepository tagRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final ExecutorService otherRequestThread = Executors.newSingleThreadExecutor();
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void tearDown() {
        otherRequestThread.close();
        tagRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("두 요청이 같은 새 태그를 동시에 저장해도 모두 성공하고, 태그는 하나만 만들어진다")
    void saveSameNewTagConcurrently_bothSucceedWithOneTag() throws Exception {
        // when
        Future<List<TagWithDisplayName>> otherResult = transactionTemplate.execute(status -> {
            tagService.getOrCreateAll(List.of("NewJeans"));
            Future<List<TagWithDisplayName>> future = saveInOtherTransaction(List.of("new jeans"));
            awaitLockWait();
            return future;
        });

        // then
        assertThat(otherResult.get(WAIT_LIMIT.toSeconds(), TimeUnit.SECONDS))
                .extracting(result -> result.tag().getName())
                .containsExactly("NEWJEANS");
        assertThat(tagRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("저장 중인 요청과 반대 순서로 태그를 입력해도, 데드락 없이 두 요청 모두 성공한다")
    void saveTagsInReverseOrderConcurrently_succeedsWithoutDeadlock() throws Exception {
        // when
        Future<List<TagWithDisplayName>> otherResult = transactionTemplate.execute(status -> {
            tagService.getOrCreateAll(List.of("아이브"));
            Future<List<TagWithDisplayName>> future = saveInOtherTransaction(List.of("에스파", "아이브"));
            awaitLockWait();
            tagService.getOrCreateAll(List.of("에스파"));
            return future;
        });

        // then
        assertThat(otherResult.get(WAIT_LIMIT.toSeconds(), TimeUnit.SECONDS))
                .extracting(result -> result.tag().getName())
                .containsExactly("에스파", "아이브");
        assertThat(tagRepository.count()).isEqualTo(2);
    }

    private Future<List<TagWithDisplayName>> saveInOtherTransaction(List<String> rawTags) {
        return otherRequestThread.submit(() ->
                transactionTemplate.execute(status -> tagService.getOrCreateAll(rawTags)));
    }

    private void awaitLockWait() {
        await("다른 트랜잭션의 락 대기")
                .atMost(WAIT_LIMIT)
                .until(() -> Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                        "SELECT EXISTS (SELECT 1 FROM pg_locks "
                                + "WHERE locktype = 'transactionid' AND NOT granted)",
                        Boolean.class)));
    }
}