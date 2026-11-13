package com.phillog.domain.drug.repository;

import com.phillog.domain.drug.entity.DrugCache;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 식약처 의약품 캐시(DrugCache) 데이터 접근 Repository.
 */
public interface DrugCacheRepository extends JpaRepository<DrugCache, Long> {

	Optional<DrugCache> findByItemSeq(String itemSeq);

	List<DrugCache> findByItemSeqIn(Collection<String> itemSeqs);

	List<DrugCache> findByItemNameContainingIgnoreCaseOrderByItemNameAsc(String keyword);

	Page<DrugCache> findByItemNameContainingIgnoreCaseOrderByItemNameAsc(
			String keyword,
			Pageable pageable
	);
}
