package com.phillog.global.common;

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
 * 모든 도메인 엔티티의 생성 일시(created_at)와 수정 일시(updated_at)를 관리하는 공통 감사 엔티티.
 */
@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseTimeEntity {

	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt;

	@LastModifiedDate
	@Column(name = "updated_at", nullable = false, columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime updatedAt;

	/**
	 * 엔티티 최초 영속화 시 타임스탬프가 비어 있으면 현재 시각으로 초기화한다.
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
	 * 엔티티 수정 시 updatedAt을 현재 시각으로 갱신한다.
	 */
	@PreUpdate
	protected void onPreUpdate() {
		this.updatedAt = OffsetDateTime.now();
	}
}
