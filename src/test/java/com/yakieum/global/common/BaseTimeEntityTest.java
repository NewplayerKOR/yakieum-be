package com.yakieum.global.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * BaseTimeEntity 및 PageResponse 단위 테스트.
 */
class BaseTimeEntityTest {

	static class SampleAuditableEntity extends BaseTimeEntity {
	}

	@Test
	@DisplayName("BaseTimeEntity 영속화 및 수정 콜백 호출 시 createdAt과 updatedAt이 자동 설정된다")
	void prePersistAndPreUpdatePopulateTimestamps() {
		SampleAuditableEntity entity = new SampleAuditableEntity();
		assertThat(entity.getCreatedAt()).isNull();
		assertThat(entity.getUpdatedAt()).isNull();

		entity.onPrePersist();
		OffsetDateTime initialCreatedAt = entity.getCreatedAt();
		OffsetDateTime initialUpdatedAt = entity.getUpdatedAt();

		assertThat(initialCreatedAt).isNotNull();
		assertThat(initialUpdatedAt).isNotNull();

		entity.onPreUpdate();
		assertThat(entity.getCreatedAt()).isEqualTo(initialCreatedAt);
		assertThat(entity.getUpdatedAt()).isAfterOrEqualTo(initialUpdatedAt);
	}

	@Test
	@DisplayName("PageResponse.from 호출 시 Spring Data Page 메타데이터를 정확하게 매핑한다")
	void pageResponseMapsSpringDataPage() {
		Page<String> page = new PageImpl<>(
				List.of("타이레놀", "판피린"),
				PageRequest.of(0, 2),
				5
		);

		PageResponse<String> response = PageResponse.from(page);

		assertThat(response.content()).containsExactly("타이레놀", "판피린");
		assertThat(response.page()).isZero();
		assertThat(response.size()).isEqualTo(2);
		assertThat(response.totalElements()).isEqualTo(5);
		assertThat(response.totalPages()).isEqualTo(3);
		assertThat(response.hasNext()).isTrue();
	}
}
