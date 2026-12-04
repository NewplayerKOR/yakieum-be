package com.yakieum.domain.drug.repository;

import com.yakieum.domain.drug.entity.PillIdentificationItem;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/**
 * 로컬 낱알식별 마스터 카탈로그(pill_identification_items) JPA 저장소.
 */
public interface PillIdentificationItemRepository
		extends JpaRepository<PillIdentificationItem, Long>,
		JpaSpecificationExecutor<PillIdentificationItem> {

	Optional<PillIdentificationItem> findByItemSeq(String itemSeq);

	@Query(value = "SELECT 1 FROM pill_identification_items LIMIT 1", nativeQuery = true)
	Optional<Integer> findAnyMarker();

	/**
	 * 전체 행 COUNT(*) 없이 LIMIT 1 조기 종료 쿼리로 로컬 카탈로그 적재 여부를 확인한다.
	 */
	default boolean existsAnyItem() {
		return findAnyMarker().isPresent();
	}
}
