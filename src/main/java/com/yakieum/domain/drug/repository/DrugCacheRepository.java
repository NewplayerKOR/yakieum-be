package com.yakieum.domain.drug.repository;

import com.yakieum.domain.drug.entity.DrugCache;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 식약처 의약품 통합 캐시({@link DrugCache})에 대한 JPA 데이터 접근 저장소이다.
 */
public interface DrugCacheRepository extends JpaRepository<DrugCache, Long> {

	Optional<DrugCache> findByItemSeq(String itemSeq);

	List<DrugCache> findByItemSeqIn(Collection<String> itemSeqs);

	List<DrugCache> findByItemNameContainingIgnoreCaseOrderByItemNameAsc(String keyword);

	/**
	 * 외부 식약처 허가 목록 API 장애 시 L2 PostgreSQL 로컬 폴백 검색에 사용한다.
	 * {@code V2} 마이그레이션의 {@code LOWER(item_name)} {@code pg_trgm} GIN 인덱스를 활용해 부분 일치 조회를 수행한다.
	 */
	Page<DrugCache> findByItemNameContainingIgnoreCaseOrderByItemNameAsc(
			String keyword,
			Pageable pageable
	);
}
