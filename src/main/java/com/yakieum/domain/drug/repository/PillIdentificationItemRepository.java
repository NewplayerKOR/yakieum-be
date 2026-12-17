package com.yakieum.domain.drug.repository;

import com.yakieum.domain.drug.entity.PillIdentificationItem;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/**
 * 로컬 낱알식별 마스터 카탈로그({@code pill_identification_items})에 대한 JPA 및 동적 Specification 조회 저장소이다.
 */
public interface PillIdentificationItemRepository
		extends JpaRepository<PillIdentificationItem, Long>,
		JpaSpecificationExecutor<PillIdentificationItem> {

	Optional<PillIdentificationItem> findByItemSeq(String itemSeq);

	/**
	 * 전체 행 수를 집계하는 {@code SELECT COUNT(*)} 대신 첫 행 발견 즉시 종료하는 {@code LIMIT 1} 네이티브 쿼리로
	 * 테이블 비어 있음 여부를 최소 비용으로 판별한다.
	 */
	@Query(value = "SELECT 1 FROM pill_identification_items LIMIT 1", nativeQuery = true)
	Optional<Integer> findAnyMarker();

	/**
	 * 로컬 낱알 카탈로그에 데이터가 1건 이상 적재되어 있는지 확인한다.
	 * 검색 결과가 0건일 때 "실제 일치 항목 없음"과 "초기 미적재 빈 카탈로그"를 구분하는 기준으로 사용한다.
	 */
	default boolean existsAnyItem() {
		return findAnyMarker().isPresent();
	}
}
