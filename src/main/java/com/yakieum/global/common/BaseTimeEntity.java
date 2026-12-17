package com.yakieum.global.common;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.OffsetDateTime;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 모든 도메인 엔티티의 생성 일시({@code created_at})와 수정 일시({@code updated_at})를
 * 공통 감사 컬럼으로 관리한다.
 * {@code JpaConfig}에 등록된 {@code OffsetDateTime} 기반 JPA Auditing과 협력하며,
 * Auditing이 비활성화된 테스트·직접 영속화 경로에서도 타임스탬프가 비지 않도록
 * JPA 라이프사이클 콜백 폴백을 함께 제공한다.
 */
@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseTimeEntity {

	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private OffsetDateTime createdAt;

	@LastModifiedDate
	@Column(name = "updated_at", nullable = false)
	private OffsetDateTime updatedAt;

	/**
	 * 엔티티 최초 영속화 시 타임스탬프가 비어 있으면 현재 시각으로 초기화한다.
	 * Spring Data JPA Auditing이 동작하지 않는 환경에서도 NOT NULL 제약을 보장한다.
	 */
	@PrePersist
	protected void onPrePersist() {
		OffsetDateTime now = OffsetDateTime.now();
		if (this.createdAt == null) {
			this.createdAt = now;
		}
		if (this.updatedAt == null) {
			this.updatedAt = now;
		}
	}

	/**
	 * 엔티티 수정 직전에 {@code updatedAt}을 현재 시각으로 갱신한다.
	 */
	@PreUpdate
	protected void onPreUpdate() {
		this.updatedAt = OffsetDateTime.now();
	}
}
