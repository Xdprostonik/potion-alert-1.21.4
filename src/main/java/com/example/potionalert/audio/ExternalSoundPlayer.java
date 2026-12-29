package com.example.potionalert.audio;

import com.example.potionalert.PotionAlert;

import net.minecraft.client.sound.OggAudioStream;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Проигрывание «внешнего» аудиофайла из папки мода.
 *
 * <p>Звук читается не из ресурсов мода, а с диска, поэтому его можно менять
 * без пересборки: файл декодируется в момент срабатывания.
 *
 * <p>Декодирование:
 * <ul>
 *     <li>{@code .ogg} — через ванильный {@link OggAudioStream} (тот же
 *     декодер, что использует сама игра),</li>
 *     <li>{@code .wav} — через {@link AudioSystem} из стандартной Java.</li>
 * </ul>
 *
 * <p>Воспроизведение идёт в отдельном потоке через {@link SourceDataLine},
 * громкость применяется как множитель амплитуды, а питч — как коэффициент
 * ресемплинга (как параметр pitch у ванильных звуков: выше тон — быстрее
 * проигрывание).
 */
public final class ExternalSoundPlayer {
	private static final int CHUNK_FRAMES = 4096;

	private static volatile SourceDataLine activeLine;
	private static volatile Thread activeThread;

	private ExternalSoundPlayer() {
	}

	public static boolean isPlaying() {
		return activeLine != null;
	}

	/**
	 * Запускает файл, останавливая предыдущий звук.
	 *
	 * @param file   путь к .ogg/.wav
	 * @param volume 0.0 – 1.0
	 * @param pitch  0.5 – 2.0
	 */
	public static void play(Path file, float volume, float pitch) {
		stop();

		float safeVolume = Math.max(0.0f, Math.min(1.0f, volume));
		float safePitch = Math.max(0.5f, Math.min(2.0f, pitch));

		if (safeVolume <= 0.0f) {
			return; // громкость 0 % — просто тишина
		}

		Thread thread = new Thread(() -> run(file, safeVolume, safePitch), "potion-alert-audio");
		thread.setDaemon(true);
		activeThread = thread;
		thread.start();
	}

	/** Останавливает текущий звук (если он играет). */
	public static void stop() {
		Thread thread = activeThread;
		activeThread = null;

		if (thread != null) {
			thread.interrupt();
		}

		SourceDataLine line = activeLine;
		activeLine = null;
		closeLine(line);
	}

	private static void run(Path file, float volume, float pitch) {
		SourceDataLine line = null;

		try {
			Decoded decoded = decode(file);
			AudioFormat format = decoded.format();
			int frameSize = format.getFrameSize();

			if (format.getChannels() < 1 || frameSize < 2) {
				throw new IOException("Неподдерживаемый аудиоформат: " + format);
			}

			line = AudioSystem.getSourceDataLine(format);
			line.open(format, Math.max(8192, CHUNK_FRAMES * frameSize * 2));
			activeLine = line;
			line.start();

			writeFrames(line, decoded, volume, pitch);

			if (line == activeLine) {
				line.drain(); // дождаться окончания проигрывания
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Exception e) {
			PotionAlert.LOGGER.warn("[Potion Alert] Не удалось воспроизвести {}: {}", file, e.toString());
			PotionAlert.LOGGER.debug("[Potion Alert] Подробности:", e);
		} finally {
			if (line != null) {
				if (line == activeLine) {
					activeLine = null;
				}

				closeLine(line);
			}

			if (activeThread == Thread.currentThread()) {
				activeThread = null;
			}
		}
	}

	private static void writeFrames(SourceDataLine line, Decoded decoded, float volume, float pitch)
			throws InterruptedException {
		byte[] pcm = decoded.pcm();
		int channels = decoded.format().getChannels();
		int bytesPerFrame = channels * 2;
		int frames = pcm.length / bytesPerFrame;

		if (frames < 2) {
			return;
		}

		byte[] buffer = new byte[CHUNK_FRAMES * bytesPerFrame];
		double position = 0.0;

		while (line == activeLine && position < frames - 1) {
			if (Thread.currentThread().isInterrupted()) {
				return;
			}

			int written = 0;

			for (int i = 0; i < CHUNK_FRAMES && position < frames - 1; i++) {
				int frame = (int) position;
				float fraction = (float) (position - frame);

				for (int channel = 0; channel < channels; channel++) {
					int offset = frame * bytesPerFrame + channel * 2;
					float first = readSample(pcm, offset);
					float second = readSample(pcm, offset + bytesPerFrame);
					float value = (first + (second - first) * fraction) * volume;

					short sample = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value));
					buffer[written++] = (byte) (sample & 0xFF);
					buffer[written++] = (byte) ((sample >> 8) & 0xFF);
				}

				position += pitch; // питч = скорость ресемплинга
			}

			if (written > 0) {
				line.write(buffer, 0, written);
			}
		}
	}

	private static float readSample(byte[] data, int offset) {
		return (short) ((data[offset] & 0xFF) | (data[offset + 1] << 8));
	}

	private static void closeLine(SourceDataLine line) {
		if (line == null) {
			return;
		}

		try {
			line.stop();
		} catch (Exception ignored) {
			// линия могла быть уже закрыта
		}

		try {
			line.close();
		} catch (Exception ignored) {
			// линия могла быть уже закрыта
		}
	}

	private static Decoded decode(Path file) throws Exception {
		String name = file.getFileName().toString().toLowerCase(Locale.ROOT);

		if (name.endsWith(".ogg")) {
			return decodeOgg(file);
		}

		if (name.endsWith(".wav")) {
			return decodeWav(file);
		}

		throw new IOException("Поддерживаются только .ogg и .wav: " + name);
	}

	private static Decoded decodeOgg(Path file) throws IOException {
		InputStream input = new BufferedInputStream(Files.newInputStream(file));

		try {
			OggAudioStream ogg = new OggAudioStream(input);
			ByteArrayOutputStream output = new ByteArrayOutputStream(1 << 16);
			int emptyReads = 0;
			ByteBuffer chunk;

			while ((chunk = ogg.read(16384)) != null) {
				if (!chunk.hasRemaining()) {
					if (++emptyReads > 8) {
						break;
					}

					continue;
				}

				emptyReads = 0;
				byte[] bytes = new byte[chunk.remaining()];
				chunk.get(bytes);
				output.write(bytes);
			}

			return new Decoded(output.toByteArray(), ogg.getFormat());
		} finally {
			input.close();
		}
	}

	private static Decoded decodeWav(Path file) throws Exception {
		try (AudioInputStream source = AudioSystem.getAudioInputStream(file.toFile())) {
			AudioFormat base = source.getFormat();
			boolean alreadyPcm16Le = base.getEncoding() == AudioFormat.Encoding.PCM_SIGNED
					&& base.getSampleSizeInBits() == 16
					&& !base.isBigEndian();

			if (alreadyPcm16Le) {
				return new Decoded(source.readAllBytes(), base);
			}

			AudioFormat target = new AudioFormat(
					AudioFormat.Encoding.PCM_SIGNED,
					base.getSampleRate(),
					16,
					Math.max(1, base.getChannels()),
					Math.max(1, base.getChannels()) * 2,
					base.getSampleRate(),
					false);

			if (!AudioSystem.isConversionSupported(target, base)) {
				throw new IOException("Не удалось конвертировать WAV в PCM 16 бит: " + base);
			}

			try (AudioInputStream converted = AudioSystem.getAudioInputStream(target, source)) {
				return new Decoded(converted.readAllBytes(), target);
			}
		}
	}

	/** Готовые к проигрыванию PCM-данные (16 бит, little-endian). */
	private record Decoded(byte[] pcm, AudioFormat format) {
	}
}
