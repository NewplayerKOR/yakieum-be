package com.phillog.domain.drug.repository;

import com.phillog.domain.drug.entity.PillIdentificationItem;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 로컬 낱알식별 마스터 카탈로그(pill_identification_items) JPA 저장소.
 */
public interface PillIdentificationItemRepository
		extends JpaRepository<PillIdentificationItem, Long>,
		JpaSpecificationExecutor<PillIdentificationItem> {

	Optional<PillIdentificationItem> findByItemSeq(String itemSeq);
}
