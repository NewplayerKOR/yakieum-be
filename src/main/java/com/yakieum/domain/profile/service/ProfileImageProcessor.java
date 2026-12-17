package com.yakieum.domain.profile.service;

import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 순수 Java(ImageIO/BufferedImage) 기반으로 프로필 아바타 이미지를 검증·축소·재인코딩하는 처리기이다 (SRS.md 5.19절).
 *
 * <p>클라이언트가 보낸 확장자나 Content-Type을 신뢰하지 않고 실제 매직 바이트(JPEG/PNG/WebP)와 5MB 용량 상한을 검증한다.
 * JPEG/PNG 이미지는 디코딩 전 헤더 해상도 상한을 확인해 메모리 폭탄(Image Bomb)을 방어한 뒤,
 * 최대 512x512px 비율 유지 축소 및 새 캔버스 재인코딩으로 GPS 위치·촬영 기기 등 EXIF 메타데이터를 완전히 제거한다.
 */
@Component
public class ProfileImageProcessor {

	// 업로드 허용 최대 원본 파일 크기(5MB)이다.
	public static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
	// 리사이즈 후 허용하는 가로·세로 최대 변 길이(512px)이다.
	public static final int MAX_DIMENSION_PX = 512;
	// 작은 압축 파일이 거대한 비트맵으로 전개되어 힙 메모리를 고갈시키는 Image Bomb 공격을 차단하기 위한 해상도·총 픽셀 수 상한이다.
	private static final int MAX_SOURCE_DIMENSION_PX = 8192;
	private static final long MAX_SOURCE_PIXELS = 25_000_000L;
	// JPEG 재인코딩 시 화질과 전송 용량의 균형을 맞추기 위한 압축 품질 계수이다.
	private static final float JPEG_OUTPUT_QUALITY = 0.85f;
	private static final int READ_BUFFER_SIZE = 8192;

	/**
	 * 검증과 정규화가 끝난 프로필 이미지 바이너리, MIME 타입, 확장자를 담는 결과 레코드이다.
	 */
	public record ProcessedProfileImage(
			byte[] bytes,
			String contentType,
			String extension
	) {
	}

	private enum DetectedFormat {
		JPEG,
		PNG,
		WEBP
	}

	/**
	 * 업로드된 멀티파트 이미지를 검증·정규화하여 스토리지 업로드용 바이트 배열과 메타데이터를 반환한다.
	 *
	 * @param file 클라이언트가 업로드한 프로필 이미지 멀티파트 파일
	 * @return 정규화된 이미지 바이너리와 Content-Type, 확장자
	 * @throws BusinessException 파일이 비어 있거나 용량·포맷·해상도 검증에 실패하면 {@link ErrorCode#PROFILE_IMAGE_INVALID}를 발생시킨다.
	 */
	public ProcessedProfileImage process(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}
		if (file.getSize() > MAX_FILE_SIZE_BYTES) {
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}
		byte[] rawBytes = readBoundedBytes(file);
		return processBytes(rawBytes);
	}

	/**
	 * 원시 바이트 배열의 용량·매직 바이트·해상도를 검증하고 포맷별 정규화를 수행한다.
	 *
	 * @param rawBytes 업로드된 원본 이미지 바이트 배열
	 * @return 스토리지 저장용으로 정규화된 이미지 결과
	 * @throws BusinessException 지원하지 않는 포맷이거나 손상·과대 이미지이면 {@link ErrorCode#PROFILE_IMAGE_INVALID}를 발생시킨다.
	 */
	public ProcessedProfileImage processBytes(byte[] rawBytes) {
		if (rawBytes == null || rawBytes.length == 0 || rawBytes.length > MAX_FILE_SIZE_BYTES) {
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}

		DetectedFormat detectedFormat = detectFormatByMagicBytes(rawBytes);
		if (detectedFormat == null) {
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}

		// 표준 JDK ImageIO는 내장 WebP 코덱을 제공하지 않으므로 매직 바이트와 용량 검증을 통과한 WebP는 원본 그대로 전달한다.
		if (detectedFormat == DetectedFormat.WEBP) {
			return new ProcessedProfileImage(rawBytes, "image/webp", "webp");
		}

		// 전체 픽셀 버퍼를 힙에 할당하기 전에 헤더 메타데이터만으로 원본 해상도와 총 픽셀 수 상한을 먼저 검증한다.
		validateSourceDimensions(rawBytes);
		BufferedImage sourceImage = decodeRasterImage(rawBytes);
		BufferedImage resizedImage = resizeIfNeeded(sourceImage, detectedFormat);
		return encodeStrippedImage(resizedImage, detectedFormat, sourceImage.getColorModel().hasAlpha());
	}

	// 클라이언트가 보고한 Content-Length(getSize)만 신뢰하지 않고 스트림 읽기 중에도 상한 초과를 즉시 차단한다.
	private byte[] readBoundedBytes(MultipartFile file) {
		try (InputStream inputStream = file.getInputStream();
				ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
			byte[] buffer = new byte[READ_BUFFER_SIZE];
			long totalRead = 0L;
			int read;
			while ((read = inputStream.read(buffer)) != -1) {
				totalRead += read;
				if (totalRead > MAX_FILE_SIZE_BYTES) {
					throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
				}
				outputStream.write(buffer, 0, read);
			}
			return outputStream.toByteArray();
		} catch (IOException ex) {
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}
	}

	// 파일 확장자나 MIME 헤더 위조를 막기 위해 선두 매직 바이트(JPEG FF D8 FF, PNG 8바이트 시그니처, WebP RIFF..WEBP)로 포맷을 판별한다.
	private DetectedFormat detectFormatByMagicBytes(byte[] data) {
		if (data.length >= 3
				&& (data[0] & 0xFF) == 0xFF
				&& (data[1] & 0xFF) == 0xD8
				&& (data[2] & 0xFF) == 0xFF) {
			return DetectedFormat.JPEG;
		}
		if (data.length >= 8
				&& (data[0] & 0xFF) == 0x89
				&& data[1] == 0x50
				&& data[2] == 0x4E
				&& data[3] == 0x47
				&& data[4] == 0x0D
				&& data[5] == 0x0A
				&& data[6] == 0x1A
				&& data[7] == 0x0A) {
			return DetectedFormat.PNG;
		}
		if (data.length >= 12
				&& data[0] == 'R'
				&& data[1] == 'I'
				&& data[2] == 'F'
				&& data[3] == 'F'
				&& data[8] == 'W'
				&& data[9] == 'E'
				&& data[10] == 'B'
				&& data[11] == 'P') {
			return DetectedFormat.WEBP;
		}
		return null;
	}

	// 전체 이미지를 디코딩하지 않고 ImageReader 헤더만 읽어 가로·세로 치수와 총 픽셀 수 상한을 검사한다.
	private void validateSourceDimensions(byte[] rawBytes) {
		try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(rawBytes))) {
			if (iis == null) {
				throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
			}
			Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
			if (!readers.hasNext()) {
				throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(iis, true, true);
				int width = reader.getWidth(0);
				int height = reader.getHeight(0);
				if (width <= 0
						|| height <= 0
						|| width > MAX_SOURCE_DIMENSION_PX
						|| height > MAX_SOURCE_DIMENSION_PX
						|| (long) width * (long) height > MAX_SOURCE_PIXELS) {
					throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
				}
			} finally {
				reader.dispose();
			}
		} catch (IOException | RuntimeException ex) {
			if (ex instanceof BusinessException businessException) {
				throw businessException;
			}
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}
	}

	private BufferedImage decodeRasterImage(byte[] rawBytes) {
		try {
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(rawBytes));
			if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
				throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
			}
			return image;
		} catch (IOException | RuntimeException ex) {
			if (ex instanceof BusinessException businessException) {
				throw businessException;
			}
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}
	}

	// 긴 변이 512px을 초과하면 비율을 유지해 축소하며, 초과하지 않아도 새 캔버스에 다시 그려 원본 메타데이터를 분리한다.
	private BufferedImage resizeIfNeeded(BufferedImage source, DetectedFormat detectedFormat) {
		int srcWidth = source.getWidth();
		int srcHeight = source.getHeight();
		int targetWidth = srcWidth;
		int targetHeight = srcHeight;

		if (srcWidth > MAX_DIMENSION_PX || srcHeight > MAX_DIMENSION_PX) {
			double scale = Math.min(
					(double) MAX_DIMENSION_PX / (double) srcWidth,
					(double) MAX_DIMENSION_PX / (double) srcHeight
			);
			targetWidth = Math.max(1, (int) Math.round(srcWidth * scale));
			targetHeight = Math.max(1, (int) Math.round(srcHeight * scale));
		}

		// 알파 채널이 있는 PNG만 투명도를 보존(TYPE_INT_ARGB)하고, 그 외 이미지는 흰색 배경의 불투명 RGB 캔버스로 정규화한다.
		boolean preserveAlpha = detectedFormat == DetectedFormat.PNG && source.getColorModel().hasAlpha();
		int imageType = preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
		BufferedImage canvas = new BufferedImage(targetWidth, targetHeight, imageType);

		Graphics2D graphics = canvas.createGraphics();
		try {
			graphics.setRenderingHint(
					RenderingHints.KEY_INTERPOLATION,
					RenderingHints.VALUE_INTERPOLATION_BICUBIC
			);
			graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			if (!preserveAlpha) {
				graphics.setColor(Color.WHITE);
				graphics.fillRect(0, 0, targetWidth, targetHeight);
			}
			graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
		} finally {
			graphics.dispose();
		}
		return canvas;
	}

	// 투명 PNG만 PNG로 유지하고 불투명 이미지는 저장 용량 절감을 위해 지정 품질의 JPEG로 재인코딩한다.
	private ProcessedProfileImage encodeStrippedImage(
			BufferedImage normalizedImage,
			DetectedFormat detectedFormat,
			boolean sourceHasAlpha
	) {
		boolean outputPng = detectedFormat == DetectedFormat.PNG && sourceHasAlpha;
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		try {
			if (outputPng) {
				ImageIO.write(normalizedImage, "png", baos);
				return new ProcessedProfileImage(baos.toByteArray(), "image/png", "png");
			}
			writeJpegWithQuality(normalizedImage, baos);
			return new ProcessedProfileImage(baos.toByteArray(), "image/jpeg", "jpg");
		} catch (IOException ex) {
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}
	}

	// 메타데이터 인자를 null로 전달해 EXIF가 재기록되지 않도록 보장하며 명시적 품질 계수로 JPEG를 인코딩한다.
	private void writeJpegWithQuality(BufferedImage image, ByteArrayOutputStream baos) throws IOException {
		Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
		if (!writers.hasNext()) {
			ImageIO.write(image, "jpg", baos);
			return;
		}
		ImageWriter writer = writers.next();
		try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
			writer.setOutput(ios);
			ImageWriteParam param = writer.getDefaultWriteParam();
			if (param.canWriteCompressed()) {
				param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
				param.setCompressionQuality(JPEG_OUTPUT_QUALITY);
			}
			writer.write(null, new IIOImage(image, null, null), param);
		} finally {
			writer.dispose();
		}
	}
}
