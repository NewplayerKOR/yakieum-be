package com.phillog.domain.drug.entity;

import com.phillog.domain.drug.dto.PillIdentifyItemResponse;
import com.phillog.global.common.BaseTimeEntity;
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
 * 식약처 의약품 낱알식별정보(MdcinGrnIdntfcInfoService03) 로컬 마스터 카탈로그 엔티티.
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
	 * API 응답 DTO(PillIdentifyItemResponse)로 변환한다.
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
