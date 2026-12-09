package com.comebackroom.domain.tag.repository;

import com.comebackroom.domain.tag.entity.Tag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;

import java.time.LocalDateTime;
import java.util.List;

public interface TagRepository extends JpaRepository<Tag, Long> {

    // 새 태그 삽입 (동일한 이름의 태그가 있으면 예외 없이 건너뜀)
    @Modifying
    @NativeQuery("""
        INSERT INTO tags (name, created_at)
        VALUES (:name, :createdAt)
        ON CONFLICT (name) DO NOTHING
    """)
    int insertIfAbsent(String name, LocalDateTime createdAt);

    List<Tag> findAllByNameIn(List<String> names);

}
