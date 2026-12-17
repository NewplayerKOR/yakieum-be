package com.yakieum.domain.notification.dto;

import java.util.Map;

/**
 * 브라우저 Service Worker로 전송할 Web Push JSON 알림 페이로드를 담는다.
 */
public record WebPushPayload(
		String title,
		String body,
		// 알림 클릭 시 PWA 클라이언트가 이동할 앱 내 상대 경로이다.
		String url,
		// 브라우저 알림 트레이에서 동일 성격의 중복 알림을 병합·대체하기 위한 식별 태그이다.
		String tag,
		// 알림 유형(type)·프로필 ID(profileId) 등 딥링크와 인앱 알림 분류에 사용하는 부가 메타데이터 맵이다.
		Map<String, Object> data
) {
	/**
	 * 부가 메타데이터({@code data})가 필요 없는 알림을 위해 빈 맵({@link Map#of()})을 기본값으로 채워 페이로드를 생성한다.
	 */
	public WebPushPayload(String title, String body, String url, String tag) {
		this(title, body, url, tag, Map.of());
	}
}
