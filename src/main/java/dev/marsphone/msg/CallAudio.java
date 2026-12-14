package dev.marsphone.msg;

import dev.marsphone.MarsPhoneClient;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * FaceTime voice without any other mod: your microphone is captured with Java's built-in sound system,
 * compressed (16 kHz mono, IMA ADPCM, ~8 KB/s) and streamed through the relay; the other side plays it.
 *
 *  - 60 ms packets; a noise gate skips silence (saves bandwidth, no hiss)
 *  - a small jitter buffer smooths out network timing; old audio is dropped so delay can't build up
 *  - mute stops sending; the speaker button switches between loud and normal volume
 */
public final class CallAudio {
	private static final float RATE = 16000f;
	private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);
	private static final int FRAME = 960;           // samples per packet (60 ms)
	private static final double GATE = 260;          // RMS below this = silence
	private static final int HANGOVER = 6;           // keep sending ~360 ms after speech

	private static volatile boolean running, muted, loud = true;
	private static volatile UUID peer;
	private static volatile String callId;
	private static volatile String error;
	private static Thread captureThread, playThread;
	private static final BlockingQueue<short[]> INCOMING = new ArrayBlockingQueue<>(12);
	private static volatile long lastHeard;

	private CallAudio() {}

	public static boolean running() {
		return running;
	}

	/** Problem with the microphone or speakers, or null. */
	public static String error() {
		return error;
	}

	/** The other person is talking right now. */
	public static boolean remoteTalking() {
		return System.currentTimeMillis() - lastHeard < 250;
	}

	public static void setMuted(boolean m) {
		muted = m;
	}

	public static void setLoud(boolean l) {
		loud = l;
	}

	public static synchronized void start(UUID to, String id) {
		stop();
		peer = to;
		callId = id;
		error = null;
		running = true;
		INCOMING.clear();
		captureThread = new Thread(CallAudio::capture, "Mars Phone mic");
		playThread = new Thread(CallAudio::play, "Mars Phone speaker");
		captureThread.setDaemon(true);
		playThread.setDaemon(true);
		captureThread.start();
		playThread.start();
	}

	public static synchronized void stop() {
		running = false;
		if (captureThread != null) captureThread.interrupt();
		if (playThread != null) playThread.interrupt();
		captureThread = playThread = null;
		INCOMING.clear();
	}

	/* ---------- microphone -> relay ---------- */

	private static void capture() {
		TargetDataLine mic = null;
		try {
			mic = (TargetDataLine) AudioSystem.getLine(new DataLine.Info(TargetDataLine.class, FORMAT));
			mic.open(FORMAT, FRAME * 2 * 4);
			mic.start();
			byte[] raw = new byte[FRAME * 2];
			short[] pcm = new short[FRAME];
			int hang = 0;
			while (running) {
				int n = 0;
				while (n < raw.length && running) n += mic.read(raw, n, raw.length - n);
				if (!running) break;
				double sum = 0;
				for (int i = 0; i < FRAME; i++) {
					pcm[i] = (short) ((raw[i * 2] & 0xFF) | (raw[i * 2 + 1] << 8));
					sum += (double) pcm[i] * pcm[i];
				}
				double rms = Math.sqrt(sum / FRAME);
				if (rms > GATE) hang = HANGOVER;
				else if (hang > 0) hang--;
				if (muted || hang == 0) continue;
				byte[] enc = Adpcm.encode(pcm);
				Relay.sendLive(peer, "W " + callId + " 1/1 " + Base64.getEncoder().encodeToString(enc));
			}
		} catch (Throwable t) {
			error = "Microphone unavailable";
			MarsPhoneClient.LOG.warn("Mars Phone: microphone unavailable", t);
		} finally {
			if (mic != null) {
				mic.stop();
				mic.close();
			}
		}
	}

	/* ---------- relay -> speakers ---------- */

	/** Audio packet from the other phone. */
	static void receive(UUID from, String id, String data) {
		if (!running || !from.equals(peer) || !id.equals(callId)) return;
		try {
			short[] pcm = Adpcm.decode(Base64.getDecoder().decode(data));
			if (pcm == null) return;
			lastHeard = System.currentTimeMillis();
			if (!INCOMING.offer(pcm)) {
				INCOMING.poll(); // too far behind: drop the oldest so delay doesn't build up
				INCOMING.offer(pcm);
			}
		} catch (IllegalArgumentException ignored) {
		}
	}

	private static void play() {
		SourceDataLine line = null;
		try {
			line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, FORMAT));
			line.open(FORMAT, FRAME * 2 * 6);
			line.start();
			byte[] out = new byte[FRAME * 2];
			boolean primed = false;
			while (running) {
				// wait for 2 packets before starting (jitter buffer), then play as they come
				if (!primed && INCOMING.size() < 2) {
					Thread.sleep(10);
					continue;
				}
				primed = true;
				short[] pcm = INCOMING.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS);
				if (pcm == null) {
					primed = false;
					continue;
				}
				float gain = loud ? 1.0f : 0.55f;
				for (int i = 0; i < pcm.length; i++) {
					int v = Math.max(-32768, Math.min(32767, Math.round(pcm[i] * gain)));
					out[i * 2] = (byte) v;
					out[i * 2 + 1] = (byte) (v >> 8);
				}
				line.write(out, 0, pcm.length * 2);
			}
		} catch (InterruptedException ignored) {
		} catch (Throwable t) {
			error = "Speakers unavailable";
			MarsPhoneClient.LOG.warn("Mars Phone: audio output unavailable", t);
		} finally {
			if (line != null) {
				line.stop();
				line.close();
			}
		}
	}

	/** IMA ADPCM, 4 bits per sample. Packet: predictor (2 bytes), step index (1 byte), sample count (2 bytes), nibbles. */
	static final class Adpcm {
		private static final int[] INDEX = {-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8};
		private static final int[] STEP = {7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80,
			88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963,
			1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132,
			7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767};

		static byte[] encode(short[] pcm) {
			int pred = pcm[0], idx = 0;
			byte[] out = new byte[5 + (pcm.length + 1) / 2];
			out[0] = (byte) pred;
			out[1] = (byte) (pred >> 8);
			out[2] = (byte) idx;
			out[3] = (byte) pcm.length;
			out[4] = (byte) (pcm.length >> 8);
			for (int i = 0; i < pcm.length; i++) {
				int step = STEP[idx], diff = pcm[i] - pred, code = 0;
				if (diff < 0) {
					code = 8;
					diff = -diff;
				}
				int delta = step >> 3;
				if (diff >= step) {
					code |= 4;
					diff -= step;
					delta += step;
				}
				if (diff >= step >> 1) {
					code |= 2;
					diff -= step >> 1;
					delta += step >> 1;
				}
				if (diff >= step >> 2) {
					code |= 1;
					delta += step >> 2;
				}
				pred = (code & 8) != 0 ? pred - delta : pred + delta;
				pred = Math.max(-32768, Math.min(32767, pred));
				idx = Math.max(0, Math.min(88, idx + INDEX[code]));
				if ((i & 1) == 0) out[5 + i / 2] = (byte) code;
				else out[5 + i / 2] |= (byte) (code << 4);
			}
			return out;
		}

		static short[] decode(byte[] in) {
			if (in.length < 5) return null;
			int pred = (short) ((in[0] & 0xFF) | (in[1] << 8)), idx = Math.max(0, Math.min(88, in[2]));
			int n = (in[3] & 0xFF) | ((in[4] & 0xFF) << 8);
			if (n > 4800 || in.length < 5 + (n + 1) / 2) return null;
			short[] pcm = new short[n];
			for (int i = 0; i < n; i++) {
				int code = (i & 1) == 0 ? in[5 + i / 2] & 0x0F : (in[5 + i / 2] >> 4) & 0x0F;
				int step = STEP[idx], delta = step >> 3;
				if ((code & 4) != 0) delta += step;
				if ((code & 2) != 0) delta += step >> 1;
				if ((code & 1) != 0) delta += step >> 2;
				pred = (code & 8) != 0 ? pred - delta : pred + delta;
				pred = Math.max(-32768, Math.min(32767, pred));
				idx = Math.max(0, Math.min(88, idx + INDEX[code]));
				pcm[i] = (short) pred;
			}
			return pcm;
		}
	}
}
