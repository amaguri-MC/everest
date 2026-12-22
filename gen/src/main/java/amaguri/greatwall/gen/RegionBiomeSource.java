package amaguri.greatwall.gen;

import amaguri.greatwall.core.GwData;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.List;
import java.util.stream.Stream;

/** 最も近い道の区間の地域でバイオームを決める。biomes は yan,loess,arid,steppe,gobi の順。 */
public class RegionBiomeSource extends BiomeSource {
	public static final MapCodec<RegionBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Biome.CODEC.listOf().fieldOf("biomes").forGetter(s -> s.biomes)
	).apply(i, RegionBiomeSource::new));

	/** 最初に使う時に一度だけ作る。 */
	private static final class H {
		static final GwRegions REGIONS = create();

		private static GwRegions create() {
			GwData.Grid g = GwData.grid();
			return new GwRegions(GwData.route(), g.x0, g.z0, g.x1, g.z1);
		}
	}

	private final List<Holder<Biome>> biomes;

	public RegionBiomeSource(List<Holder<Biome>> biomes) {
		if (biomes.size() != GwRegions.REGIONS.size()) throw new IllegalArgumentException("biomes は5つ必要");
		this.biomes = List.copyOf(biomes);
	}

	@Override
	protected MapCodec<? extends BiomeSource> codec() {
		return CODEC;
	}

	@Override
	protected Stream<Holder<Biome>> collectPossibleBiomes() {
		return biomes.stream();
	}

	@Override
	public Holder<Biome> getNoiseBiome(int qx, int qy, int qz, Climate.Sampler sampler) {
		return biomes.get(H.REGIONS.at((qx << 2) + 2, (qz << 2) + 2));
	}
}
