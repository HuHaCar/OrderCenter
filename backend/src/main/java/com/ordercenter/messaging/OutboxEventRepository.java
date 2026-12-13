package com.ordercenter.messaging;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    List<OutboxEvent> findTop50ByStatusOrderByIdAsc(String status);

    /**
     * 原子认领事件，避免多个发布线程或实例重复发送。
     */
    @Modifying
    @Transactional
    @Query("""
            update OutboxEvent e
               set e.status = 'PROCESSING'
             where e.id = :id
               and e.status = 'PENDING'
            """)
    int claim(@Param("id") Long id);
}
