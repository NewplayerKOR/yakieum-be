package com.phillog.domain.notification.dto;

import java.util.Map;

/**
 * Web Push 알림 페이로드 DTO.
 */
public record WebPushPayload(
		String title,
		String body,
		String url,
		String tag,
		Map<String, Object> data
) {
	public WebPushPayload(String title, String body, String url, String tag) {
		this(title, body, url, tag, Map.of());
	}
}
