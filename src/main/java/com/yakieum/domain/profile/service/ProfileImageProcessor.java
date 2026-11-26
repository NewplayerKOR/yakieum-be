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
 * 순수 Java(ImageIO/BufferedImage) 기반 프로필 아바타 이미지 검증·축소·재인코딩 처리기 (SRS.md 5.19절).
 *
 * <p>최대 5MB 크기 및 매직 바이트(JPEG/PNG/WebP)를 검증하고, JPEG/PNG 이미지는 최대 512x512px 비율 유지 축소 및
 * 재인코딩을 수행하여 EXIF(GPS 위치·촬영 기기) 메타데이터를 완전 제거한다.
 */
@Component
public class ProfileImageProcessor {

	public static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
	public static final int MAX_DIMENSION_PX = 512;
	private static final int MAX_SOURCE_DIMENSION_PX = 8192;
	private static final long MAX_SOURCE_PIXELS = 25_000_000L;
	private static final float JPEG_OUTPUT_QUALITY = 0.85f;
	private static final int READ_BUFFER_SIZE = 8192;

	/**
	 * 정규화된 프로필 이미지 바이너리 결과.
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
	 * 원시 바이트 배열을 직접 검증·정규화한다.
	 */
	public ProcessedProfileImage processBytes(byte[] rawBytes) {
		if (rawBytes == null || rawBytes.length == 0 || rawBytes.length > MAX_FILE_SIZE_BYTES) {
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}

		DetectedFormat detectedFormat = detectFormatByMagicBytes(rawBytes);
		if (detectedFormat == null) {
			throw new BusinessException(ErrorCode.PROFILE_IMAGE_INVALID);
		}

		if (detectedFormat == DetectedFormat.WEBP) {
			return new ProcessedProfileImage(rawBytes, "image/webp", "webp");
		}

		validateSourceDimensions(rawBytes);
		BufferedImage sourceImage = decodeRasterImage(rawBytes);
		BufferedImage resizedImage = resizeIfNeeded(sourceImage, detectedFormat);
		return encodeStrippedImage(resizedImage, detectedFormat, sourceImage.getColorModel().hasAlpha());
	}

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
