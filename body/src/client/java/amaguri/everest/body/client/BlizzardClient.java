package amaguri.everest.body.client;

import amaguri.everest.body.ModBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** 吹雪の client 表示: 横に流れる雪の粒・風の音（視界の霧は FogRendererMixin が {@link #applyFogEnd} を使う）。 */
public final class BlizzardClient {
	/** サーバーから届いた状態。 */
	private static volatile boolean active;
	/** なめらかに 0〜1 で追いかける強さ（約 5 秒で満ちる）。 */
	private static float intensity;
	private static float prevIntensity;
	private static int soundCooldown;

	private BlizzardClient() {}

	static void setActive(boolean on) {
		active = on;
	}

	static void reset() {
		active = false;
		intensity = 0f;
		prevIntensity = 0f;
		soundCooldown = 0;
	}

	public static float intensity() {
		return intensity;
	}

	/** 描画フレーム間で補間した強さ（霧用）。 */
	public static float smoothIntensity(float partial) {
		return prevIntensity + (intensity - prevIntensity) * partial;
	}

	/** 霧の終わりの距離。吹雪の強さ 1 で 24 ブロック。ふだん（0）は元の値のまま。 */
	public static float applyFogEnd(float original, float strength) {
		if (strength <= 0.001f) {
			return original;
		}
		float k = 1f - strength;
		return Math.min(original, 24f + k * k * 3000f);
	}

	public static float applyFogStart(float original, float strength) {
		if (strength <= 0.001f) {
			return original;
		}
		float k = 1f - strength;
		return Math.min(original, 2f + k * k * 600f);
	}

	static void tick(Minecraft mc) {
		prevIntensity = intensity;
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		boolean on = active && p != null && level != null && BodyTempClient.inEverest(mc);
		float target = on ? 1f : 0f;
		if (intensity < target) {
			intensity = Math.min(target, intensity + 0.01f);
		} else if (intensity > target) {
			intensity = Math.max(target, intensity - 0.01f);
		}
		if (p == null || level == null || intensity <= 0.02f || mc.isPaused()) {
			return;
		}
		boolean outdoors = level.canSeeSky(BlockPos.containing(p.getX(), p.getEyeY(), p.getZ()));
		RandomSource r = level.getRandom();
		double t = level.getGameTime() * 0.05;
		double gust = 0.75 + 0.25 * Math.sin(t) + 0.12 * Math.sin(t * 2.7);
		// 風は東から西へ、すこし北へ流れる
		double wx = -0.55 * gust;
		double wz = -0.18 * gust;
		if (outdoors) {
			int n = Math.round(26f * intensity);
			for (int i = 0; i < n; i++) {
				double x = p.getX() + (r.nextDouble() - 0.35) * 22.0;
				double y = p.getEyeY() + (r.nextDouble() - 0.45) * 9.0;
				double z = p.getZ() + (r.nextDouble() - 0.5) * 22.0;
				level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, wx, -0.05, wz);
			}
		}
		if (--soundCooldown <= 0) {
			float vol = (outdoors ? 1.0f : 0.3f) * intensity;
			level.playLocalSound(p.getX(), p.getY(), p.getZ(), ModBody.BLIZZARD_WIND, SoundSource.WEATHER, vol, 1.0f, false);
			soundCooldown = 170;
		}
	}
}
