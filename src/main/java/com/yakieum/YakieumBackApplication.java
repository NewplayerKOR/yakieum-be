package com.yakieum;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 약이음(yakieum) 백엔드 REST API 서버의 Spring Boot 진입점을 정의한다.
 * {@code com.yakieum} 하위 도메인·전역 설정·보안 필터 체인 및 인프라 빈을 자동 구성한다.
 */
@SpringBootApplication
public class YakieumBackApplication {

	public static void main(String[] args) {
		SpringApplication.run(YakieumBackApplication.class, args);
	}

}
