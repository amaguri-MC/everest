package amaguri.greatwall.test;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.gen.GwChunkGenerator;
import amaguri.greatwall.gen.GwGen;
import amaguri.greatwall.gen.GwRegions;
import amaguri.greatwall.gen.RegionBiomeSource;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** W1: 生成器の登録と、代表地点の列が GwData と一致すること。 */
public class GenGameTest {
	private static void check(boolean ok, String msg) {
		if (!ok) throw new AssertionError(msg);
	}

	private static List<Holder<Biome>> biomes(GameTestHelper helper) {
		List<Holder<Biome>> list = new ArrayList<>();
		for (String id : GwRegions.REGIONS) {
			ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("greatwall", id));
			list.add(helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(key));
		}
		return list;
	}

	@GameTest
	public void registered(GameTestHelper helper) {
		check(BuiltInRegistries.CHUNK_GENERATOR.containsKey(GwGen.GENERATOR_ID), "chunk generator not registered");
		check(BuiltInRegistries.BIOME_SOURCE.containsKey(GwGen.BIOME_SOURCE_ID), "biome source not registered");
		RegionBiomeSource src = new RegionBiomeSource(biomes(helper));
		check(src.possibleBiomes().size() == 5, "5 biomes");
		GwRoute r = GwData.route();
		int end = r.total();
		check(src.getNoiseBiome((int) r.x[0] >> 2, 0, (int) r.z[0] >> 2, null) == biomes(helper).get(0), "yan at start");
		check(src.getNoiseBiome((int) r.x[end] >> 2, 0, (int) r.z[end] >> 2, null) == biomes(helper).get(4), "gobi at end");
		helper.succeed();
	}

	@GameTest
	public void columnsMatchData(GameTestHelper helper) {
		GwData.Grid g = GwData.grid();
		GwRoute r = GwData.route();
		GwChunkGenerator gen = new GwChunkGenerator(new RegionBiomeSource(biomes(helper)));
		LevelHeightAccessor h = LevelHeightAccessor.create(GwData.MIN_Y, GwData.HEIGHT);
		// 道の始点・海・山(金山嶺)・黄土(老牛湾)・ゴビ(終点)
		int[][] points = {at(r, 6), {g.x1 - 100, (int) r.z[0]}, at(r, 9000), at(r, 33000), at(r, r.total())};
		for (int[] p : points) {
			int x = p[0], z = p[1];
			int surface = g.surfaceY(x, z), water = g.waterY(x, z), top = Math.max(surface, water);
			NoiseColumn col = gen.getBaseColumn(x, z, h, null);
			BlockState s = col.getBlock(surface);
			check(!s.isAir() && !s.is(Blocks.WATER), "ground at " + x + "," + z);
			check(col.getBlock(top + 1).isAir(), "air above " + x + "," + z);
			if (water > surface) check(col.getBlock(water).is(Blocks.WATER), "water at " + x + "," + z);
			check(!col.getBlock(surface - 7).isAir(), "filled below " + x + "," + z);
		}
		check(gen.getBaseColumn(g.x0, g.z0, h, null).getBlock(0).is(Blocks.BARRIER), "barrier at border");
		helper.succeed();
	}

	private static int[] at(GwRoute r, int s) {
		return new int[] {(int) Math.floor(r.x[s]), (int) Math.floor(r.z[s])};
	}
}
