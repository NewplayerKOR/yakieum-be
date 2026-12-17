package com.yakieum.domain.drug.repository;

import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.domain.drug.entity.PillIdentificationItem;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 식약처 낱알식별 마스터 카탈로그를 대량 적재하기 위한 고속 멱등 JDBC Batch Upsert 저장소이다.
 *
 * <p>수만 건 규모의 마스터 카탈로그를 100건 페이지 단위로 적재할 때 JPA {@code IDENTITY} 전략의 배치 삽입 제약과
 * 1차 캐시·조회 오버헤드를 피하기 위해 {@link JdbcTemplate#batchUpdate}를 직접 사용한다.
 * 운영 PostgreSQL에서는 {@code created_at}을 유지하면서 최신 컬럼만 갱신하는 {@code ON CONFLICT (item_seq) DO UPDATE}를
 * 실행하고, H2 테스트 환경에서는 {@code ON CONFLICT} 호환성 차이를 흡수하기 위해 {@code MERGE INTO} 구문으로 폴백한다.
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class PillIdentificationBatchRepository {

	private static final String POSTGRES_UPSERT_SQL = """
			INSERT INTO pill_identification_items (
				created_at, updated_at, item_seq, item_name, entp_name,
				drug_shape, color_class1, color_class2, print_front, print_back,
				chart, class_name, item_image_url, synced_at
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			ON CONFLICT (item_seq) DO UPDATE SET
				updated_at = EXCLUDED.updated_at,
				item_name = EXCLUDED.item_name,
				entp_name = EXCLUDED.entp_name,
				drug_shape = EXCLUDED.drug_shape,
				color_class1 = EXCLUDED.color_class1,
				color_class2 = EXCLUDED.color_class2,
				print_front = EXCLUDED.print_front,
				print_back = EXCLUDED.print_back,
				chart = EXCLUDED.chart,
				class_name = EXCLUDED.class_name,
				item_image_url = EXCLUDED.item_image_url,
				synced_at = EXCLUDED.synced_at
			""";

	private static final String H2_MERGE_SQL = """
			MERGE INTO pill_identification_items (
				created_at, updated_at, item_seq, item_name, entp_name,
				drug_shape, color_class1, color_class2, print_front, print_back,
				chart, class_name, item_image_url, synced_at
			) KEY (item_seq) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""";

	private final JdbcTemplate jdbcTemplate;
	private volatile Boolean postgresDialect;

	/**
	 * 수신된 낱알 항목 목록을 {@code item_seq} 기준으로 중복 제거한 뒤 단일 JDBC 배치로 Upsert한다.
	 *
	 * @param rawItems 식약처 API에서 수집한 원본 낱알 항목 목록
	 * @param syncedAt 배치 동기화 기준 시각(null이면 현재 시각 사용)
	 * @return 실제로 Upsert 대상에 포함된 유효 항목 수
	 */
	@Transactional
	public int upsertBatch(List<PillIdentifyItemResponse> rawItems, OffsetDateTime syncedAt) {
		if (rawItems == null || rawItems.isEmpty()) {
			return 0;
		}
		// 동일 배치 안에 중복 item_seq가 있으면 PostgreSQL ON CONFLICT DO UPDATE가
		// "cannot affect row a second time" 오류를 발생시키므로 사전 중복 제거한다.
		Map<String, PillIdentifyItemResponse> deduplicated = new LinkedHashMap<>();
		for (PillIdentifyItemResponse item : rawItems) {
			if (item == null || isBlank(item.itemSeq()) || isBlank(item.itemName())) {
				continue;
			}
			String normalizedSeq = truncate(item.itemSeq().trim(), PillIdentificationItem.MAX_ITEM_SEQ_LENGTH);
			deduplicated.put(normalizedSeq, item);
		}
		if (deduplicated.isEmpty()) {
			return 0;
		}

		List<PillIdentifyItemResponse> batch = new ArrayList<>(deduplicated.values());
		OffsetDateTime effectiveSyncedAt = syncedAt != null ? syncedAt : OffsetDateTime.now();
		Timestamp timestamp = Timestamp.from(effectiveSyncedAt.toInstant());
		String sql = isPostgreSql() ? POSTGRES_UPSERT_SQL : H2_MERGE_SQL;

		// 식약처 비정형 장문 값으로 인해 전체 페이지 배치가 롤백되지 않도록 컬럼 최대 길이에 맞춰 절단한다.
		jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
			@Override
			public void setValues(PreparedStatement ps, int index) throws SQLException {
				PillIdentifyItemResponse item = batch.get(index);
				ps.setTimestamp(1, timestamp);
				ps.setTimestamp(2, timestamp);
				ps.setString(3, truncate(item.itemSeq(), PillIdentificationItem.MAX_ITEM_SEQ_LENGTH));
				ps.setString(4, truncate(item.itemName(), PillIdentificationItem.MAX_ITEM_NAME_LENGTH));
				ps.setString(5, truncateNullable(item.entpName(), PillIdentificationItem.MAX_ENTP_NAME_LENGTH));
				ps.setString(6, truncateNullable(item.drugShape(), PillIdentificationItem.MAX_DRUG_SHAPE_LENGTH));
				ps.setString(7, truncateNullable(item.colorClass1(), PillIdentificationItem.MAX_COLOR_CLASS_LENGTH));
				ps.setString(8, truncateNullable(item.colorClass2(), PillIdentificationItem.MAX_COLOR_CLASS_LENGTH));
				ps.setString(9, truncateNullable(item.printFront(), PillIdentificationItem.MAX_PRINT_LENGTH));
				ps.setString(10, truncateNullable(item.printBack(), PillIdentificationItem.MAX_PRINT_LENGTH));
				ps.setString(11, trimNullable(item.chart()));
				ps.setString(12, truncateNullable(item.className(), PillIdentificationItem.MAX_CLASS_NAME_LENGTH));
				ps.setString(13, truncateNullable(item.itemImageUrl(), PillIdentificationItem.MAX_IMAGE_URL_LENGTH));
				ps.setTimestamp(14, timestamp);
			}

			@Override
			public int getBatchSize() {
				return batch.size();
			}
		});
		return batch.size();
	}

	/**
	 * JDBC 메타데이터로 PostgreSQL 여부를 최초 1회 판별해 캐싱한다.
	 * 메타데이터 조회에 실패하면 테스트 호환성을 우선해 H2 {@code MERGE INTO} 구문으로 폴백한다.
	 */
	private boolean isPostgreSql() {
		Boolean cached = this.postgresDialect;
		if (cached != null) {
			return cached;
		}
		boolean detected = false;
		DataSource dataSource = jdbcTemplate.getDataSource();
		if (dataSource != null) {
			try (Connection conn = dataSource.getConnection()) {
				String productName = conn.getMetaData().getDatabaseProductName();
				detected = productName != null && productName.toLowerCase(Locale.ROOT).contains("postgresql");
			} catch (SQLException ex) {
				log.warn("DB 방언 판별 실패로 H2 호환 MERGE 구문으로 폴백합니다.", ex);
			}
		}
		this.postgresDialect = detected;
		return detected;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static String trimNullable(String value) {
		if (isBlank(value)) {
			return null;
		}
		return value.trim();
	}

	private static String truncateNullable(String value, int maxLength) {
		String trimmed = trimNullable(value);
		if (trimmed == null) {
			return null;
		}
		return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
	}

	private static String truncate(String value, int maxLength) {
		String trimmed = value.trim();
		return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
	}
}
