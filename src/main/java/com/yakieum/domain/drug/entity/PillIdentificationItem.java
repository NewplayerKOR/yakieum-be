package com.yakieum.domain.drug.entity;

import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 식약처 의약품 낱알식별정보(MdcinGrnIdntfcInfoService03) 전체 품목을 보관하는 로컬 마스터 카탈로그 엔티티이다.
 *
 * <p>외형 4종 조건의 부분 일치 검색({@code LOWER(col) LIKE '%...%'})을 가속하기 위해
 * {@code V5__phase14_pill_identification_catalog.sql} Flyway 마이그레이션으로 {@code drug_shape}, {@code color_class1},
 * {@code color_class2}, {@code print_front}, {@code print_back} 5개 컬럼에 {@code pg_trgm} GIN 인덱스가 적용되어 있다.
 * 컬럼 최대 길이 상수({@code MAX_*_LENGTH})는 JDBC Batch Upsert 시 사전 절단 기준으로도 공용한다.
 */
@Getter
@Entity
@Table(
		name = "pill_identification_items",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_pill_identification_items_item_seq", columnNames = {"item_seq"})
		},
		indexes = {
				@Index(name = "idx_pill_id_items_item_name", columnList = "item_name"),
				@Index(name = "idx_pill_id_items_drug_shape", columnList = "drug_shape")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PillIdentificationItem extends BaseTimeEntity {

	public static final int MAX_ITEM_SEQ_LENGTH = 50;
	public static final int MAX_ITEM_NAME_LENGTH = 500;
	public static final int MAX_ENTP_NAME_LENGTH = 300;
	public static final int MAX_DRUG_SHAPE_LENGTH = 100;
	public static final int MAX_COLOR_CLASS_LENGTH = 100;
	public static final int MAX_PRINT_LENGTH = 500;
	public static final int MAX_CLASS_NAME_LENGTH = 200;
	public static final int MAX_IMAGE_URL_LENGTH = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "item_seq", nullable = false, length = MAX_ITEM_SEQ_LENGTH)
	private String itemSeq;

	@Column(name = "item_name", nullable = false, length = MAX_ITEM_NAME_LENGTH)
	private String itemName;

	@Column(name = "entp_name", length = MAX_ENTP_NAME_LENGTH)
	private String entpName;

	@Column(name = "drug_shape", length = MAX_DRUG_SHAPE_LENGTH)
	private String drugShape;

	@Column(name = "color_class1", length = MAX_COLOR_CLASS_LENGTH)
	private String colorClass1;

	@Column(name = "color_class2", length = MAX_COLOR_CLASS_LENGTH)
	private String colorClass2;

	@Column(name = "print_front", length = MAX_PRINT_LENGTH)
	private String printFront;

	@Column(name = "print_back", length = MAX_PRINT_LENGTH)
	private String printBack;

	@Column(name = "chart", columnDefinition = "TEXT")
	private String chart;

	@Column(name = "class_name", length = MAX_CLASS_NAME_LENGTH)
	private String className;

	@Column(name = "item_image_url", length = MAX_IMAGE_URL_LENGTH)
	private String itemImageUrl;

	@Column(name = "synced_at", nullable = false)
	private OffsetDateTime syncedAt;

	@Builder
	public PillIdentificationItem(
			String itemSeq,
			String itemName,
			String entpName,
			String drugShape,
			String colorClass1,
			String colorClass2,
			String printFront,
			String printBack,
			String chart,
			String className,
			String itemImageUrl,
			OffsetDateTime syncedAt
	) {
		this.itemSeq = itemSeq;
		this.itemName = itemName;
		this.entpName = entpName;
		this.drugShape = drugShape;
		this.colorClass1 = colorClass1;
		this.colorClass2 = colorClass2;
		this.printFront = printFront;
		this.printBack = printBack;
		this.chart = chart;
		this.className = className;
		this.itemImageUrl = itemImageUrl;
		this.syncedAt = syncedAt != null ? syncedAt : OffsetDateTime.now();
	}

	/**
	 * 엔티티 필드를 낱알 식별 API 응답 DTO({@link PillIdentifyItemResponse})로 변환한다.
	 */
	public PillIdentifyItemResponse toResponse() {
		return new PillIdentifyItemResponse(
				itemSeq,
				itemName,
				entpName,
				drugShape,
				colorClass1,
				colorClass2,
				printFront,
				printBack,
				chart,
				className,
				itemImageUrl
		);
	}
}
