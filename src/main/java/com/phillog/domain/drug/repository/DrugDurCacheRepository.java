package com.phillog.domain.drug.repository;

import com.phillog.domain.drug.entity.DrugDurCache;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 식약처 DUR 안전성 캐시(DrugDurCache) 데이터 접근 Repository.
 */
public interface DrugDurCacheRepository extends JpaRepository<DrugDurCache, Long> {

	Optional<DrugDurCache> findByItemSeq(String itemSeq);

	List<DrugDurCache> findByItemSeqIn(Collection<String> itemSeqs);
}
