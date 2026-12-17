package com.yakieum.domain.drug.repository;

import com.yakieum.domain.drug.entity.DrugDurCache;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 식약처 DUR 8대 안전성 로컬 캐시({@link DrugDurCache})에 대한 JPA 데이터 접근 저장소이다.
 */
public interface DrugDurCacheRepository extends JpaRepository<DrugDurCache, Long> {

	Optional<DrugDurCache> findByItemSeq(String itemSeq);

	/**
	 * 다건 품목기준코드의 DUR 캐시를 IN 절로 일괄 조회해 교차 검증 시 N+1 쿼리를 방지한다.
	 */
	List<DrugDurCache> findByItemSeqIn(Collection<String> itemSeqs);
}
