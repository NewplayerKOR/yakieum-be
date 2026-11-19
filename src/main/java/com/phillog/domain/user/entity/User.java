package com.phillog.domain.user.entity;

import com.phillog.domain.notification.entity.NotificationType;
import com.phillog.global.common.BaseTimeEntity;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

/**
 * 서비스 로그인 주체(회원 계정) 엔티티.
 */
@Getter
@Entity
@Table(
		name = "users",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_users_email", columnNames = {"email"}),
				@UniqueConstraint(name = "uk_users_provider", columnNames = {"auth_provider", "provider_id"})
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseTimeEntity {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "email", nullable = false, length = 255)
	private String email;

	@Column(name = "password_hash", length = 255)
	private String passwordHash;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(name = "auth_provider", nullable = false, length = 30)
	private AuthProvider authProvider;

	@Column(name = "provider_id", length = 255)
	private String providerId;

	@Column(name = "push_enabled", nullable = false)
	private boolean pushEnabled = true;

	@ColumnDefault("false")
	@Column(name = "quiet_hours_enabled", nullable = false)
	private boolean quietHoursEnabled = false;

	@Column(name = "quiet_start_time")
	private LocalTime quietStartTime;

	@Column(name = "quiet_end_time")
	private LocalTime quietEndTime;

	@ColumnDefault("true")
	@Column(name = "receive_intake_reminder", nullable = false)
	private boolean receiveIntakeReminder = true;

	@ColumnDefault("true")
	@Column(name = "receive_missed_alert", nullable = false)
	private boolean receiveMissedAlert = true;

	@ColumnDefault("true")
	@Column(name = "receive_caregiver_taken_alert", nullable = false)
	private boolean receiveCaregiverTakenAlert = true;

	@ColumnDefault("true")
	@Column(name = "receive_low_stock_alert", nullable = false)
	private boolean receiveLowStockAlert = true;

	@Column(name = "timezone", nullable = false, length = 50)
	private String timezone = "Asia/Seoul";

	@Builder
	public User(
			String email,
			String passwordHash,
			String name,
			AuthProvider authProvider,
			String providerId,
			Boolean pushEnabled,
			Boolean quietHoursEnabled,
			LocalTime quietStartTime,
			LocalTime quietEndTime,
			Boolean receiveIntakeReminder,
			Boolean receiveMissedAlert,
			Boolean receiveCaregiverTakenAlert,
			Boolean receiveLowStockAlert,
			String timezone
	) {
		this.email = email;
		this.passwordHash = passwordHash;
		this.name = name;
		this.authProvider = authProvider != null ? authProvider : AuthProvider.LOCAL;
		this.providerId = providerId;
		this.pushEnabled = pushEnabled != null ? pushEnabled : true;
		this.quietHoursEnabled = quietHoursEnabled != null ? quietHoursEnabled : false;
		this.quietStartTime = quietStartTime;
		this.quietEndTime = quietEndTime;
		this.receiveIntakeReminder = receiveIntakeReminder != null ? receiveIntakeReminder : true;
		this.receiveMissedAlert = receiveMissedAlert != null ? receiveMissedAlert : true;
		this.receiveCaregiverTakenAlert = receiveCaregiverTakenAlert != null ? receiveCaregiverTakenAlert : true;
		this.receiveLowStockAlert = receiveLowStockAlert != null ? receiveLowStockAlert : true;
		this.timezone = (timezone != null && !timezone.isBlank()) ? timezone : "Asia/Seoul";
	}

	/**
	 * 회원 기본 정보 및 알림 설정을 변경한다.
	 */
	public void updateInfo(String name, Boolean pushEnabled, String timezone) {
		if (name != null && !name.isBlank()) {
			this.name = name;
		}
		if (pushEnabled != null) {
			this.pushEnabled = pushEnabled;
		}
		if (timezone != null && !timezone.isBlank()) {
			this.timezone = timezone;
		}
	}

	/**
	 * 회원의 알림 세부 수신 설정 및 방해 금지 시간을 부분 수정한다 (SRS.md 5.11절, API_SPEC.md 10.6절).
	 */
	public void updateNotificationPreferences(
			Boolean pushEnabled,
			Boolean quietHoursEnabled,
			LocalTime quietStartTime,
			LocalTime quietEndTime,
			Boolean receiveIntakeReminder,
			Boolean receiveMissedAlert,
			Boolean receiveCaregiverTakenAlert,
			Boolean receiveLowStockAlert
	) {
		boolean nextQuietHoursEnabled = quietHoursEnabled != null ? quietHoursEnabled : this.quietHoursEnabled;
		LocalTime nextQuietStartTime = quietStartTime != null ? quietStartTime : this.quietStartTime;
		LocalTime nextQuietEndTime = quietEndTime != null ? quietEndTime : this.quietEndTime;

		if (nextQuietHoursEnabled) {
			if (nextQuietStartTime == null || nextQuietEndTime == null) {
				throw new BusinessException(
						ErrorCode.COMMON_INVALID_INPUT,
						"방해 금지 시간을 활성화하려면 시작 시각과 종료 시각을 모두 입력해야 합니다."
				);
			}
			if (nextQuietStartTime.equals(nextQuietEndTime)) {
				throw new BusinessException(
						ErrorCode.COMMON_INVALID_INPUT,
						"방해 금지 시작 시각과 종료 시각은 서로 달라야 합니다."
				);
			}
		}

		if (pushEnabled != null) {
			this.pushEnabled = pushEnabled;
		}
		this.quietHoursEnabled = nextQuietHoursEnabled;
		this.quietStartTime = nextQuietStartTime;
		this.quietEndTime = nextQuietEndTime;
		if (receiveIntakeReminder != null) {
			this.receiveIntakeReminder = receiveIntakeReminder;
		}
		if (receiveMissedAlert != null) {
			this.receiveMissedAlert = receiveMissedAlert;
		}
		if (receiveCaregiverTakenAlert != null) {
			this.receiveCaregiverTakenAlert = receiveCaregiverTakenAlert;
		}
		if (receiveLowStockAlert != null) {
			this.receiveLowStockAlert = receiveLowStockAlert;
		}
	}

	/**
	 * 지정된 알림 유형의 수신 토글이 활성화되어 있는지 반환한다.
	 */
	public boolean isNotificationTypeEnabled(NotificationType type) {
		if (type == null) {
			return true;
		}
		return switch (type) {
			case INTAKE_REMINDER, INTAKE_SNOOZE_REMINDER -> this.receiveIntakeReminder;
			case CAREGIVER_MISSED_ALERT -> this.receiveMissedAlert;
			case CAREGIVER_TAKEN_ALERT -> this.receiveCaregiverTakenAlert;
			case LOW_STOCK_ALERT -> this.receiveLowStockAlert;
		};
	}

	/**
	 * 기준 시각이 회원의 타임존 기준 방해 금지 시간대에 속하는지 판정한다.
	 * 주간 구간(start < end)은 [start, end), 자정 경계 구간(start > end)은 [start, 24:00) U [00:00, end)로 평가한다.
	 */
	public boolean isInQuietHours(OffsetDateTime referenceTime) {
		if (!this.quietHoursEnabled
				|| this.quietStartTime == null
				|| this.quietEndTime == null
				|| this.quietStartTime.equals(this.quietEndTime)) {
			return false;
		}

		OffsetDateTime effectiveTime = referenceTime != null ? referenceTime : OffsetDateTime.now(DEFAULT_ZONE_ID);
		LocalTime localNow = effectiveTime.atZoneSameInstant(resolveZoneId()).toLocalTime();

		if (this.quietStartTime.isBefore(this.quietEndTime)) {
			return !localNow.isBefore(this.quietStartTime) && localNow.isBefore(this.quietEndTime);
		}
		return !localNow.isBefore(this.quietStartTime) || localNow.isBefore(this.quietEndTime);
	}

	/**
	 * 회원의 타임존 문자열을 ZoneId로 변환한다(누락·오류 시 Asia/Seoul 폴백).
	 */
	public ZoneId resolveZoneId() {
		if (this.timezone != null && !this.timezone.isBlank()) {
			try {
				return ZoneId.of(this.timezone.trim());
			} catch (DateTimeException ignored) {
				return DEFAULT_ZONE_ID;
			}
		}
		return DEFAULT_ZONE_ID;
	}

	/**
	 * 회원의 암호화된 비밀번호 해시를 갱신한다.
	 */
	public void updatePasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}
}
