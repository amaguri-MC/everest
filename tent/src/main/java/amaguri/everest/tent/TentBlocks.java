package amaguri.everest.tent;

import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** テントのブロックとアイテムの登録。 */
public final class TentBlocks {
	public static final String NS = "everest";

	/** 側面（黄色）。 */
	public static final Block TENT_WALL = registerBlock("tent_wall", TentWallBlock::new, props(0));
	/** 屋根（オレンジ）。中から見て暗くならないよう少し光る。 */
	public static final Block TENT_ROOF = registerBlock("tent_roof", TentRoofBlock::new, props(7));
	public static final Item TENT_ITEM = registerItem();

	private TentBlocks() {}

	private static BlockBehaviour.Properties props(int light) {
		return BlockBehaviour.Properties.of()
			.strength(-1.0F, 3600000.0F)
			.sound(SoundType.WOOL)
			.noLootTable()
			// 見た目は斜めの板と段（1 マスを埋めない）。隣の面を消さない・視界と窒息の判定もしない
			.noOcclusion()
			.isViewBlocking((s, l, p) -> false)
			.isSuffocating((s, l, p) -> false)
			.lightLevel(s -> light);
	}

	/** TentShape のマス → 置くブロックの状態（部品と向き）。 */
	public static BlockState stateFor(TentShape.Cell c) {
		Direction f = TentPartBlock.facing(c.facing());
		if (c.kind() == TentShape.Kind.ROOF) {
			return TENT_ROOF.defaultBlockState().setValue(TentPartBlock.FACING, f)
				.setValue(TentRoofBlock.PIECE, TentRoofBlock.Piece.valueOf(c.part().name()));
		}
		return TENT_WALL.defaultBlockState().setValue(TentPartBlock.FACING, f)
			.setValue(TentWallBlock.PIECE, TentWallBlock.Piece.valueOf(c.part().name()));
	}

	private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NS, name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
	}

	private static Item registerItem() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NS, "tent"));
		return Registry.register(BuiltInRegistries.ITEM, key,
			new TentItem(new Item.Properties().setId(key).stacksTo(1).useItemDescriptionPrefix()));
	}

	/** クラス初期化（登録）を起こすだけ。 */
	public static void init() {}
}
