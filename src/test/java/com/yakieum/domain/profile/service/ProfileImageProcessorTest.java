package com.yakieum.domain.profile.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yakieum.domain.profile.service.ProfileImageProcessor.ProcessedProfileImage;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

/**
 * ProfileImageProcessor 단위 테스트 (5MB 제한, 매직 바이트 검증, 512px 비율 축소, EXIF 제거, 알파 PNG 보존).
 */
class ProfileImageProcessorTest {

	private final ProfileImageProcessor processor = new ProfileImageProcessor();

	@Test
	@DisplayName("빈 파일, 5MB 초과 파일, 미지원 매직 바이트 파일은 400 PROFILE_IMAGE_INVALID를 반환한다")
	void rejectsNullEmptyOversizedAndUnsupportedFiles() {
		assertThatThrownBy(() -> processor.process(null))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_IMAGE_INVALID);

		MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.jpg", MediaType.IMAGE_JPEG_VALUE, new byte[0]);
		assertThatThrownBy(() -> processor.process(emptyFile))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_IMAGE_INVALID);

		byte[] oversized = new byte[(int) ProfileImageProcessor.MAX_FILE_SIZE_BYTES + 1];
		oversized[0] = (byte) 0xFF;
		oversized[1] = (byte) 0xD8;
		oversized[2] = (byte) 0xFF;
		MockMultipartFile bigFile = new MockMultipartFile("file", "big.jpg", MediaType.IMAGE_JPEG_VALUE, oversized);
		assertThatThrownBy(() -> processor.process(bigFile))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_IMAGE_INVALID);

		MockMultipartFile textSpoof = new MockMultipartFile(
				"file",
				"fake.jpg",
				MediaType.IMAGE_JPEG_VALUE,
				"<html>not an image</html>".getBytes(StandardCharsets.UTF_8)
		);
		assertThatThrownBy(() -> processor.process(textSpoof))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_IMAGE_INVALID);

		byte[] corruptedJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01, 0x02, 0x03};
		assertThatThrownBy(() -> processor.processBytes(corruptedJpeg))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_IMAGE_INVALID);
	}

	@Test
	@DisplayName("1200x800 JPEG는 최대 512px 비율 유지(512x341)로 축소되고 주입된 EXIF GPS 메타데이터가 완전 제거된다")
	void resizesLargeJpegAndStripsExifMetadata() throws Exception {
		byte[] originalJpeg = createJpegBytes(1200, 800);
		String fakeGpsMarker = "FAKE_GPS_LAT_37.5665_LON_126.9780";
		byte[] jpegWithExif = injectApp1ExifSegment(originalJpeg, fakeGpsMarker);

		assertThat(new String(jpegWithExif, StandardCharsets.ISO_8859_1)).contains(fakeGpsMarker);

		MockMultipartFile file = new MockMultipartFile("file", "camera.jpg", MediaType.IMAGE_JPEG_VALUE, jpegWithExif);
		ProcessedProfileImage processed = processor.process(file);

		assertThat(processed.contentType()).isEqualTo("image/jpeg");
		assertThat(processed.extension()).isEqualTo("jpg");
		assertThat(new String(processed.bytes(), StandardCharsets.ISO_8859_1))
				.doesNotContain(fakeGpsMarker)
				.doesNotContain("Exif");

		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(processed.bytes()));
		assertThat(decoded).isNotNull();
		assertThat(decoded.getWidth()).isEqualTo(512);
		assertThat(decoded.getHeight()).isEqualTo(341);
	}

	@Test
	@DisplayName("투명 채널(Alpha)을 가진 600x300 PNG는 512x256 PNG로 축소·재인코딩되며 알파 채널을 보존한다")
	void resizesAlphaPngAndPreservesTransparency() throws Exception {
		BufferedImage alphaImage = new BufferedImage(600, 300, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = alphaImage.createGraphics();
		g.setColor(new Color(37, 99, 235, 128));
		g.fillRect(100, 50, 200, 100);
		g.dispose();

		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageIO.write(alphaImage, "png", baos);

		ProcessedProfileImage processed = processor.processBytes(baos.toByteArray());

		assertThat(processed.contentType()).isEqualTo("image/png");
		assertThat(processed.extension()).isEqualTo("png");

		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(processed.bytes()));
		assertThat(decoded).isNotNull();
		assertThat(decoded.getWidth()).isEqualTo(512);
		assertThat(decoded.getHeight()).isEqualTo(256);
		assertThat(decoded.getColorModel().hasAlpha()).isTrue();
	}

	@Test
	@DisplayName("불투명 PNG는 JPEG로 재인코딩되고, 유효한 WebP 매직 바이트는 image/webp로 정규화된다")
	void handlesOpaquePngAndValidWebp() throws Exception {
		BufferedImage opaquePng = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageIO.write(opaquePng, "png", baos);

		ProcessedProfileImage processedPng = processor.processBytes(baos.toByteArray());
		assertThat(processedPng.contentType()).isEqualTo("image/jpeg");
		assertThat(processedPng.extension()).isEqualTo("jpg");

		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(processedPng.bytes()));
		assertThat(decoded.getWidth()).isEqualTo(200);
		assertThat(decoded.getHeight()).isEqualTo(200);

		byte[] validWebpHeader = new byte[]{
				'R', 'I', 'F', 'F', 0x10, 0x00, 0x00, 0x00,
				'W', 'E', 'B', 'P', 'V', 'P', '8', ' '
		};
		ProcessedProfileImage processedWebp = processor.processBytes(validWebpHeader);
		assertThat(processedWebp.contentType()).isEqualTo("image/webp");
		assertThat(processedWebp.extension()).isEqualTo("webp");
		assertThat(processedWebp.bytes()).isEqualTo(validWebpHeader);
	}

	private byte[] createJpegBytes(int width, int height) throws Exception {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.setColor(Color.BLUE);
		g.fillRect(0, 0, width, height);
		g.dispose();

		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageIO.write(image, "jpg", baos);
		return baos.toByteArray();
	}

	private byte[] injectApp1ExifSegment(byte[] jpegBytes, String gpsText) {
		byte[] payload = ("Exif\0\0" + gpsText).getBytes(StandardCharsets.ISO_8859_1);
		int segmentLength = payload.length + 2;
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		// SOI (FF D8)
		out.write(jpegBytes, 0, 2);
		// APP1 marker (FF E1) + big-endian length + EXIF payload
		out.write(0xFF);
		out.write(0xE1);
		out.write((segmentLength >> 8) & 0xFF);
		out.write(segmentLength & 0xFF);
		out.write(payload, 0, payload.length);
		// Remainder of original JPEG
		out.write(jpegBytes, 2, jpegBytes.length - 2);
		return out.toByteArray();
	}
}
