package com.smartdistribution.ai.summary.repository;

import com.smartdistribution.ai.summary.entity.OperationalSummary;
import com.smartdistribution.ai.summary.entity.OperationalSummaryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OperationalSummaryRepository extends JpaRepository<OperationalSummary, Long> {

    //同一位使用者同時只能有一筆產生中的摘要
    boolean existsByRequestedByAndStatus(Long requestedBy, OperationalSummaryStatus status);

    //只看得到自己產生的摘要時用
    Page<OperationalSummary> findAllByRequestedBy(Long requestedBy, Pageable pageable);

    //啟動時找出上次中斷、還停在產生中的摘要
    List<OperationalSummary> findAllByStatus(OperationalSummaryStatus status);
}
