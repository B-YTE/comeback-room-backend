package com.comebackroom.domain.report.repository;

import com.comebackroom.domain.report.entity.Report;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReportRepository extends JpaRepository<Report, Long> {

    Optional<Report> findByRoomId(Long roomId);
}
