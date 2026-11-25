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
 * 식약처 낱알식별 마스터 카탈로그 고속 멱등 배치 Upsert 저장소.
 * PostgreSQL에서는 ON CONFLICT DO UPDATE, H2 테스트 환경에서는 MERGE INTO 구문을 사용한다.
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
	 * 수신된 낱알 항목 목록을 item_seq 기준 중복 제거 후 배치 Upsert한다.
	 *
	 * @return 실제로 Upsert 대상에 포함된 유효 항목 수
	 */
	@Transactional
	public int upsertBatch(List<PillIdentifyItemResponse> rawItems, OffsetDateTime syncedAt) {
		if (rawItems == null || rawItems.isEmpty()) {
			return 0;
		}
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
