package com.yakieum.domain.user.entity;

import com.yakieum.domain.notification.entity.NotificationType;
import com.yakieum.global.common.BaseTimeEntity;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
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
 * 서비스 로그인 주체(회원 계정) 엔티티를 정의한다.
 * {@code email}과 {@code (auth_provider, provider_id)} 복합 유니크 제약으로 계정 중복을 차단하며,
 * 푸시 수신 토글·방해 금지 시간·타임존 등 회원 단위 알림 환경 설정을 함께 관리한다.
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

	// 타임존 설정이 누락되거나 잘못된 IANA ID가 저장된 경우 적용할 기본 기준 타임존이다.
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

	/**
	 * 회원 엔티티를 생성하며 생략된 선택 필드에 서비스 기본 정책값을 적용한다.
	 * 기본값은 {@code authProvider=LOCAL}, {@code pushEnabled=true}, {@code quietHoursEnabled=false},
	 * 세부 알림 수신 {@code true}, {@code timezone="Asia/Seoul"}이다.
	 */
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
	 * 회원 기본 정보와 푸시·타임존 설정을 부분 수정한다.
	 * {@code null}이거나 공백만 포함된 필드는 기존 값을 유지한다.
	 *
	 * @param name        변경할 회원 표시 이름
	 * @param pushEnabled 전체 푸시 알림 수신 여부
	 * @param timezone    변경할 IANA 타임존 문자열(예: {@code Asia/Seoul})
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
	 * 회원의 알림 세부 수신 토글과 방해 금지 시간 설정을 부분 수정한다.
	 * {@code null}로 전달된 항목은 기존 설정을 유지하며, 방해 금지 시간이 최종적으로 활성화되면
	 * 시작·종료 시각이 모두 존재하고 서로 달라야 하는 불변식을 검증한다.
	 *
	 * @throws BusinessException 방해 금지 시간 활성화 상태에서 시작·종료 시각이 누락되었거나 동일한 경우({@code COMMON_INVALID_INPUT})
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
		// 부분 수정 요청에서도 기존 값과 병합한 최종 상태 기준으로 방해 금지 시간 유효성을 먼저 검증한다.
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
	 * 다시 알림({@code INTAKE_SNOOZE_REMINDER})은 복약 알림 토글을 공유하며, 유형이 {@code null}이면 누락 방지를 위해 허용한다.
	 *
	 * @param type 판별할 알림 유형
	 * @return 해당 알림 유형 수신 허용 여부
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
	 * 주간 구간({@code start < end})은 {@code [start, end)}, 자정 경계 구간({@code start > end})은
	 * {@code [start, 24:00) ∪ [00:00, end)} 반열린 구간으로 평가하며, 설정이 불완전하면 {@code false}를 반환한다.
	 *
	 * @param referenceTime 판정 기준 시각({@code null}이면 {@code Asia/Seoul} 현재 시각을 사용한다)
	 * @return 방해 금지 시간대 포함 여부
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

		// 주간 구간(start < end)은 구간 포함 여부로, 자정 경계 구간(start > end)은 양 끝단 합집합으로 판정한다.
		if (this.quietStartTime.isBefore(this.quietEndTime)) {
			return !localNow.isBefore(this.quietStartTime) && localNow.isBefore(this.quietEndTime);
		}
		return !localNow.isBefore(this.quietStartTime) || localNow.isBefore(this.quietEndTime);
	}

	/**
	 * 회원의 타임존 문자열을 {@link ZoneId}로 변환한다.
	 * 값이 비어 있거나 유효하지 않은 IANA 타임존 문자열이면 예외를 전파하지 않고 {@code Asia/Seoul}로 폴백한다.
	 *
	 * @return 해석된 회원 타임존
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
	 * 호출 측에서 BCrypt 등으로 인코딩한 해시 문자열을 전달해야 하며 평문 저장을 금지한다.
	 *
	 * @param passwordHash 인코딩된 새 비밀번호 해시
	 */
	public void updatePasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}
}
