package com.yakieum.domain.drug.client;

import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.global.common.PageResponse;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬·테스트 및 외부 API 키 미설정 환경에서 식약처 낱알 식별 검색을 대체하는 기본 Mock 어댑터이다.
 * {@code mfds.pill-identification.enabled}가 {@code false}이거나 설정이 생략된 경우({@code matchIfMissing=true})
 * 기본 Bean으로 활성화되어 외부 네트워크 호출 없이 낱알 식별 기능을 검증할 수 있도록 한다.
 */
@Component
@ConditionalOnProperty(
		prefix = "mfds.pill-identification",
		name = "enabled",
		havingValue = "false",
		matchIfMissing = true
)
public class MockPillIdentificationClient implements PillIdentificationClient {

	// 실제 식약처 낱알식별 응답 스키마와 동일한 대표 의약품 6종 샘플 데이터이다.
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

	/**
	 * 내장 샘플 목록({@code SAMPLE_PILLS})에 모양·색상·각인 부분 일치 필터를 적용하고
	 * 0-based 페이지 단위로 슬라이싱한 결과를 반환한다.
	 */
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

	// 색상은 주색상(colorClass1)과 보조색상(colorClass2) 중 하나라도 일치하면 통과시킨다.
	private boolean matchesColor(PillIdentifyItemResponse item, String colorFilter) {
		if (colorFilter == null || colorFilter.isBlank()) {
			return true;
		}
		return matches(item.colorClass1(), colorFilter) || matches(item.colorClass2(), colorFilter);
	}

	// 대소문자를 구분하지 않는 부분 일치(contains)로 판별하며, 필터 값이 비어 있으면 전체 항목을 허용한다.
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
