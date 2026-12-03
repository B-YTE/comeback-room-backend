package com.comebackroom.domain.poll.repository;

import com.comebackroom.domain.poll.entity.Poll;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PollRepository extends JpaRepository<Poll, Long> {

    @Query("""
    SELECT p
    FROM Poll p
    JOIN FETCH p.pollOptionList o
    WHERE p.room.id = :roomId
    ORDER BY o.id ASC
    """)
    List<Poll> findAllWithOptionsByRoomId(@Param("roomId") Long roomId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT p FROM Poll p WHERE p.id = :pollId")
    Optional<Poll> findByIdForShare(@Param("pollId") Long pollId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Poll p WHERE p.id = :pollId")
    Optional<Poll> findByIdForUpdate(@Param("pollId") Long pollId);
}
