package com.phillog.domain.drug.client;

import com.phillog.domain.drug.dto.PillIdentifyItemResponse;
import com.phillog.global.common.PageResponse;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬·테스트 및 외부 키 미설정 환경에서 식약처 낱알 식별 검색을 대체하는 기본 Mock 어댑터.
 */
@Component
@ConditionalOnProperty(
		prefix = "mfds.pill-identification",
		name = "enabled",
		havingValue = "false",
		matchIfMissing = true
)
public class MockPillIdentificationClient implements PillIdentificationClient {

	private static final List<PillIdentifyItemResponse> SAMPLE_PILLS = List.of(
			new PillIdentifyItemResponse(
					"202106092",
					"타이레놀정500밀리그람(아세트아미노펜)",
					"한국존슨앤드존슨판매(유)",
					"장방형",
					"하양",
					null,
					"TYLENOL",
					"500",
					"흰색의 장방형 필름코팅정제",
					"해열.진통.소염제",
					"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/147426403087300104"
			),
			new PillIdentifyItemResponse(
					"201307507",
					"애드빌리퀴겔연질캡슐(이부프로펜)",
					"한국화이자제약(주)",
					"타원형",
					"초록",
					null,
					"Advil",
					null,
					"초록색의 투명한 타원형 연질캡슐",
					"해열.진통.소염제",
					"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/147426403087300105"
			),
			new PillIdentifyItemResponse(
					"197800159",
					"게보린정",
					"삼진제약(주)",
					"삼각형",
					"분홍",
					null,
					"GEV",
					null,
					"연한 분홍색의 삼각형 정제",
					"해열.진통.소염제",
					"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/147426403087300106"
			),
			new PillIdentifyItemResponse(
					"199900668",
					"아스피린프로텍트정100밀리그람",
					"바이엘코리아(주)",
					"원형",
					"하양",
					null,
					"BAYER",
					"100",
					"백색의 원형 장용필름코팅정",
					"동맥경화용제",
					"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/147426403087300107"
			),
			new PillIdentifyItemResponse(
					"199001540",
					"노바스크정5밀리그람(암로디핀베실산염)",
					"한국비아트리스제약(주)",
					"팔각형",
					"하양",
					null,
					"AML-5",
					"Pfizer",
					"흰색의 팔각형 정제",
					"혈압강하제",
					"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/147426403087300108"
			),
			new PillIdentifyItemResponse(
					"198600371",
					"훼스탈플러스정",
					"(주)한독",
					"원형",
					"연두",
					null,
					"FP",
					null,
					"연한 녹색의 원형 당의정",
					"건위소화제",
					"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/147426403087300109"
			)
	);

	@Override
	public PageResponse<PillIdentifyItemResponse> identify(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	) {
		List<PillIdentifyItemResponse> filtered = SAMPLE_PILLS.stream()
				.filter(item -> matches(item.drugShape(), shape))
				.filter(item -> matchesColor(item, color))
				.filter(item -> matches(item.printFront(), printFront))
				.filter(item -> matches(item.printBack(), printBack))
				.toList();

		int totalElements = filtered.size();
		int fromIndex = Math.min(page * size, totalElements);
		int toIndex = Math.min(fromIndex + size, totalElements);
		List<PillIdentifyItemResponse> content = filtered.subList(fromIndex, toIndex);
		int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
		boolean hasNext = (long) (page + 1) * size < totalElements;

		return new PageResponse<>(
				content,
				page,
				size,
				totalElements,
				totalPages,
				hasNext
		);
	}

	private boolean matchesColor(PillIdentifyItemResponse item, String colorFilter) {
		if (colorFilter == null || colorFilter.isBlank()) {
			return true;
		}
		return matches(item.colorClass1(), colorFilter) || matches(item.colorClass2(), colorFilter);
	}

	private boolean matches(String fieldValue, String filterValue) {
		if (filterValue == null || filterValue.isBlank()) {
			return true;
		}
		if (fieldValue == null || fieldValue.isBlank()) {
			return false;
		}
		return fieldValue.toLowerCase(Locale.ROOT).contains(filterValue.trim().toLowerCase(Locale.ROOT));
	}
}
