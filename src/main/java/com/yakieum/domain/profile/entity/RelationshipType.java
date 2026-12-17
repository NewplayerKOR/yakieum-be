package com.yakieum.domain.profile.entity;

/**
 * 프로필 소유자와 복용 대상자 간의 가족·보호 관계를 구분하는 Enum이다.
 *
 * <p>{@link #SELF}는 회원 가입 시 생성되는 본인 기본 프로필을 식별하며,
 * {@code ProfileService}에서 삭제 및 다른 관계 유형으로의 변경을 차단한다.
 */
public enum RelationshipType {
	SELF,
	PARENT,
	CHILD,
	SPOUSE,
	PATIENT,
	OTHER
}
